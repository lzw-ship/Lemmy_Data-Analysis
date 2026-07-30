package service

import api.DbStats
import db.DatabaseModule
import db.tables.{Communities, Posts}
import slick.jdbc.MySQLProfile.api._

import scala.concurrent.{ExecutionContext, Future}

/**
  * 管理类操作：数据库统计、清空数据等。
  * 所有操作都通过 REST 接口暴露，方便在 Web 界面调用。
  */
class AdminService(dbModule: DatabaseModule)(implicit ec: ExecutionContext) {

  private val db = dbModule.db

  def getDbStats(): Future[DbStats] = {
    val communityCount = Communities.query.length.result
    val postCount      = Posts.query.length.result

    val action = for {
      c <- communityCount
      p <- postCount
    } yield DbStats(c, p)

    db.run(action.transactionally)
  }

  def clearAllData(): Future[Unit] = {
    val action =
      for {
        _ <- Posts.query.delete
        _ <- Communities.query.delete
      } yield ()

    db.run(action.transactionally)
  }
}
