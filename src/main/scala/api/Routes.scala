package api

import akka.actor.typed.ActorSystem
import akka.http.scaladsl.model.headers._
import akka.http.scaladsl.model.{ContentTypes, HttpEntity, HttpHeader, HttpMethods, HttpResponse, StatusCodes}
import akka.http.scaladsl.server.Directives._
import akka.http.scaladsl.server.{Route, RouteResult}
import lemmy.LemmyClient
import service.{AdminService, CollectorService, StatsService}

import scala.concurrent.{ExecutionContext, Future}

/**
  * 对外 REST 路由。
  * 目前包含：
  *   - /api/health                     健康检查
  *   - /api/lemmy/site                代理调用 Lemmy /api/v3/site
  *   - /api/stats/posts-per-day       发帖量时间序列（当前为模拟数据）
  *   - /api/collect/run-once          触发一次 Lemmy 数据采集
  *   - /api/admin/db-stats            查看当前数据库中的社区数、帖子数
  *   - /api/admin/clear-data          清空社区和帖子数据
  */
class Routes(
    lemmyClient: LemmyClient,
    statsService: StatsService,
    collectorService: CollectorService,
    adminService: AdminService
)(implicit system: ActorSystem[Nothing], ec: ExecutionContext)
    extends JsonSupport {

  // Local Vite development server only. Configure a reverse proxy for production CORS and authentication.
  private val corsResponseHeaders = List[HttpHeader](
    `Access-Control-Allow-Origin`(HttpOrigin("http://localhost:5173")),
    `Access-Control-Allow-Headers`("Content-Type", "X-Requested-With"),
    `Access-Control-Allow-Methods`(HttpMethods.GET, HttpMethods.POST, HttpMethods.OPTIONS)
  )

  private def withCors(route: Route): Route =
    respondWithHeaders(corsResponseHeaders) {
      options {
        complete(HttpResponse(StatusCodes.OK).withHeaders(corsResponseHeaders))
      } ~ route
    }

  private val apiRoutes: Route =
    pathPrefix("api") {
      concat(
        path("health") {
          get {
            complete("OK")
          }
        },
        pathPrefix("admin") {
          concat(
            path("db-stats") {
              get {
                onSuccess(adminService.getDbStats()) { stats =>
                  complete(stats)
                }
              }
            },
            path("clear-data") {
              post {
                complete(adminService.clearAllData().map(_ => "all data cleared"))
              }
            }
          )
        },
        pathPrefix("collect") {
          path("run-once") {
            post {
              parameters("communityPages".as[Int].withDefault(2), "postPages".as[Int].withDefault(2)) {
                (communityPages, postPages) =>
                  // 异步执行采集，立即返回（避免代理超时）
                  collectorService.collectOnce(communityPages, postPages)
                  complete(StatusCodes.OK, s"采集任务已启动")
              }
            }
          }
        },
        pathPrefix("lemmy") {
          path("site") {
            get {
              onSuccess(lemmyClient.getSiteInfo()) { json =>
                complete(HttpEntity(ContentTypes.`application/json`, json))
              }
            }
          }
        },
        pathPrefix("stats") {
          concat(
            path("posts-per-day") {
              parameters("days".as[Int].withDefault(7)) { days =>
                get {
                  onSuccess(statsService.getPostsPerDay(days)) { resp =>
                    complete(resp)
                  }
                }
              }
            },
            path("community-ranking") {
              parameters("limit".as[Int].withDefault(10)) { limit =>
                get {
                  onSuccess(statsService.getCommunityRanking(limit)) { resp =>
                    complete(resp)
                  }
                }
              }
            },
            path("post-score-distribution") {
              get {
                onSuccess(statsService.getPostScoreDistribution()) { resp =>
                  complete(resp)
                }
              }
            },
            path("community-activity") {
              parameters("limit".as[Int].withDefault(10)) { limit =>
                get {
                  onSuccess(statsService.getCommunityActivity(limit)) { resp =>
                    complete(resp)
                  }
                }
              }
            },
            path("posting-time-heatmap") {
              get {
                onSuccess(statsService.getPostingTimeHeatmap()) { resp =>
                  complete(resp)
                }
              }
            },
            path("top-authors") {
              parameters("limit".as[Int].withDefault(20)) { limit =>
                get {
                  onSuccess(statsService.getTopAuthors(limit)) { resp =>
                    complete(resp)
                  }
                }
              }
            },
            path("content-type-analysis") {
              get {
                onSuccess(statsService.getContentTypeAnalysis()) { resp =>
                  complete(resp)
                }
              }
            },
            path("post-quality-analysis") {
              get {
                onSuccess(statsService.getPostQualityAnalysis()) { resp =>
                  complete(resp)
                }
              }
            },
            path("community-size-distribution") {
              get {
                onSuccess(statsService.getCommunitySizeDistribution()) { resp =>
                  complete(resp)
                }
              }
            },
            path("query-communities") {
              parameters("limit".as[Int].withDefault(20)) { limit =>
                get {
                  onSuccess(statsService.queryCommunities(limit)) { resp =>
                    complete(resp)
                  }
                }
              }
            },
            path("query-posts") {
              parameters("limit".as[Int].withDefault(20)) { limit =>
                get {
                  onSuccess(statsService.queryPosts(limit)) { resp =>
                    complete(resp)
                  }
                }
              }
            }
          )
        }
      )
    }

  /** 对外暴露的完整路由（带 CORS 处理） */
  val route: Route = withCors(apiRoutes)
}
