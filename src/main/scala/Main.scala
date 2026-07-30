import akka.actor.typed.ActorSystem
import akka.actor.typed.scaladsl.Behaviors
import akka.http.scaladsl.Http
import api.Routes
import config.AppConfig
import db.DatabaseModule
import db.tables.{Communities, Posts}
import lemmy.LemmyClient
import service.{AdminService, CollectorService, StatsService}

import slick.jdbc.MySQLProfile.api._

import scala.concurrent.{Await, ExecutionContextExecutor}
import scala.concurrent.duration._
import scala.util.{Failure, Success}

object Main {
  def main(args: Array[String]): Unit = {
    println("=" * 60)
    println("Lemmy Data Analytics Platform")
    println("Version: 0.2.0")
    println("=" * 60)

    implicit val system: ActorSystem[Nothing] = ActorSystem(Behaviors.empty, "lemmy-backend-system")
    implicit val ec: ExecutionContextExecutor = system.executionContext

    println("[INFO] Loading configuration...")
    val appConfig      = AppConfig.load()
    val databaseModule = DatabaseModule(appConfig.mysql)

    println("[INFO] Initializing database schema...")
    val schema = Communities.query.schema ++ Posts.query.schema
    Await.result(databaseModule.db.run(schema.createIfNotExists), 30.seconds)
    println("[INFO] Database schema ready")

    val lemmyClient      = new LemmyClient(appConfig.lemmy.baseUrl, appConfig.lemmy.requestTimeout)
    val statsService     = new StatsService(databaseModule)
    val collectorService = new CollectorService(lemmyClient, databaseModule)
    val adminService     = new AdminService(databaseModule)

    // 汇总所有对外 API 路由
    val apiRoutes = new Routes(lemmyClient, statsService, collectorService, adminService)

    val binding = Http().newServerAt(appConfig.http.host, appConfig.http.port).bind(apiRoutes.route)

    binding.onComplete {
      case Success(b) =>
        val address = b.localAddress
        println("\n" + "=" * 60)
        println("[SUCCESS] Server started successfully!")
        println("=" * 60)
        println(s"Server URL:    http://${address.getHostString}:${address.getPort}/")
        println(s"Health Check:  http://${appConfig.http.host}:${appConfig.http.port}/api/health")
        println(s"Frontend URL:  http://localhost:5173")
        println("=" * 60)
        println("\nAvailable API Endpoints:")
        println("  - GET  /api/health")
        println("  - GET  /api/admin/db-stats")
        println("  - POST /api/collect/run-once")
        println("  - GET  /api/stats/posts-per-day")
        println("  - GET  /api/stats/community-ranking")
        println("  - GET  /api/stats/community-activity")
        println("  - GET  /api/stats/top-authors")
        println("  - GET  /api/stats/posting-time-heatmap")
        println("  - GET  /api/stats/content-type-analysis")
        println("=" * 60)
      case Failure(ex) =>
        println("\n[ERROR] HTTP server binding failed!")
        ex.printStackTrace()
        println("Application will exit.")
        databaseModule.close()
        system.terminate()
    }

    println("\n[INFO] Press Enter to stop the server...")
    scala.io.StdIn.readLine()

    println("\n[INFO] Shutting down server...")
    databaseModule.close()
    system.terminate()
    Await.result(system.whenTerminated, 30.seconds)
    println("[INFO] Server stopped. Goodbye!")
  }
}
