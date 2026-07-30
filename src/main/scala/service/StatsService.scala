package service

import api.{PostsPerDayResponse, TimeSeriesPoint}
import db.DatabaseModule
import db.tables.{Communities, Posts}
import slick.jdbc.MySQLProfile.api._
import spray.json._
import DefaultJsonProtocol._

import scala.concurrent.{ExecutionContext, Future}
import java.time.{LocalDate, LocalDateTime}

/**
  * 统计服务 - 从数据库获取真实数据
  */
class StatsService(dbModule: DatabaseModule)(implicit ec: ExecutionContext) {

  private val db = dbModule.db

  /**
    * 获取每日发帖量趋势
    */
  def getPostsPerDay(days: Int): Future[PostsPerDayResponse] = {
    val now = LocalDate.now()
    val from = now.minusDays(days.toLong - 1L)
    val fromDateTime = from.atStartOfDay()

    val query = Posts.query
      .filter(_.publishedAt >= fromDateTime)
      .map(p => p.publishedAt)
      .result

    db.run(query).map { timestamps =>
      // 按日期分组统计
      val countsByDate = timestamps
        .groupBy(ts => ts.toLocalDate.toString)
        .view
        .mapValues(_.size)
        .toMap

      // 生成完整的日期序列（包括没有数据的日期）
      val points = (0 until days).map { i =>
        val date = from.plusDays(i.toLong)
        val dateStr = date.toString
        val count = countsByDate.getOrElse(dateStr, 0)
        TimeSeriesPoint(dateStr, count)
      }

      PostsPerDayResponse(points)
    }
  }

  /**
    * 获取社区帖子数量排行
    */
  def getCommunityRanking(limit: Int): Future[JsValue] = {
    val query = sql"""
      SELECT c.name, COUNT(p.id) as post_count
      FROM community c
      LEFT JOIN post p ON c.lemmy_id = p.community_id
      GROUP BY c.id, c.name
      ORDER BY post_count DESC
      LIMIT $limit
    """.as[(String, Int)]

    db.run(query).map { results =>
      val communities = results.map { case (name, count) =>
        JsObject(
          "name" -> JsString(name),
          "postCount" -> JsNumber(count)
        )
      }
      JsObject("communities" -> JsArray(communities.toVector))
    }
  }

  /**
    * 获取帖子热度分布（按点赞数分段统计）
    */
  def getPostScoreDistribution(): Future[JsValue] = {
    val query = Posts.query.map(_.score).result

    db.run(query).map { scores =>
      // 定义分数区间
      val ranges = Seq(
        ("0-10", 0, 10),
        ("11-50", 11, 50),
        ("51-100", 51, 100),
        ("101-500", 101, 500),
        ("500+", 501, Int.MaxValue)
      )

      val distribution = ranges.map { case (label, min, max) =>
        val count = scores.count(s => s >= min && s <= max)
        JsObject(
          "range" -> JsString(label),
          "count" -> JsNumber(count)
        )
      }.filter { obj =>
        // 过滤掉数量为0的区间
        obj.fields("count").asInstanceOf[JsNumber].value > 0
      }

      JsObject("distribution" -> JsArray(distribution.toVector))
    }
  }

  /**
    * 获取社区活跃度分析（日活/周活/月活）
    */
  def getCommunityActivity(limit: Int = 10): Future[JsValue] = {
    val query = Communities.query
      .filter(_.usersActiveMonth > 0)
      .sortBy(_.usersActiveMonth.desc)
      .take(limit)
      .result

    db.run(query).map { results =>
      val communities = results.map { c =>
        JsObject(
          "name" -> JsString(c.name),
          "activeDay" -> JsNumber(c.usersActiveDay),
          "activeWeek" -> JsNumber(c.usersActiveWeek),
          "activeMonth" -> JsNumber(c.usersActiveMonth),
          "subscribers" -> JsNumber(c.subscriberCount)
        )
      }
      JsObject("communities" -> JsArray(communities.toVector))
    }
  }

  /**
    * 获取发帖时间热力图数据（按小时和星期统计）
    */
  def getPostingTimeHeatmap(): Future[JsValue] = {
    val query = Posts.query.map(_.publishedAt).result

    db.run(query).map { timestamps =>
      // 统计每个小时和星期的发帖数
      val heatmapData = timestamps.groupBy { ts =>
        val dayOfWeek = ts.getDayOfWeek.getValue // 1-7 (Monday-Sunday)
        val hour = ts.getHour // 0-23
        (dayOfWeek, hour)
      }.map { case ((day, hour), posts) =>
        JsObject(
          "day" -> JsNumber(day),
          "hour" -> JsNumber(hour),
          "count" -> JsNumber(posts.size)
        )
      }

      JsObject("heatmap" -> JsArray(heatmapData.toVector))
    }
  }

  /**
    * 获取TOP作者排行榜
    */
  def getTopAuthors(limit: Int = 20): Future[JsValue] = {
    val query = Posts.query
      .filter(_.authorName.isDefined)
      .map(p => (p.authorName, p.score, p.commentsCount))
      .result

    db.run(query).map { results =>
      val authorStats = results
        .collect { case (Some(name), score, comments) => (name, score, comments) }
        .groupBy(_._1)
        .map { case (name, posts) =>
          val postCount = posts.size
          val avgScore = if (postCount > 0) posts.map(_._2).sum / postCount else 0
          val totalComments = posts.map(_._3).sum
          (name, postCount, avgScore, totalComments)
        }
        .toSeq
        .sortBy(-_._2)
        .take(limit)

      val authors = authorStats.map { case (name, postCount, avgScore, totalComments) =>
        JsObject(
          "name" -> JsString(name),
          "postCount" -> JsNumber(postCount),
          "avgScore" -> JsNumber(avgScore),
          "totalComments" -> JsNumber(totalComments)
        )
      }
      JsObject("authors" -> JsArray(authors.toVector))
    }
  }

  /**
    * 获取内容类型分析（有URL、有缩略图、纯文本）
    */
  def getContentTypeAnalysis(): Future[JsValue] = {
    val query = Posts.query.map(p => (p.url, p.thumbnailUrl)).result

    db.run(query).map { posts =>
      val withUrl = posts.count(_._1.isDefined)
      val withThumbnail = posts.count(_._2.isDefined)
      val textOnly = posts.count(p => p._1.isEmpty && p._2.isEmpty)

      val types = Seq(
        JsObject("type" -> JsString("链接帖子"), "count" -> JsNumber(withUrl)),
        JsObject("type" -> JsString("图片帖子"), "count" -> JsNumber(withThumbnail)),
        JsObject("type" -> JsString("纯文本"), "count" -> JsNumber(textOnly))
      ).filter(obj => obj.fields("count").asInstanceOf[JsNumber].value > 0)

      JsObject("types" -> JsArray(types.toVector))
    }
  }

  /**
    * 获取帖子质量分析（点赞率）
    */
  def getPostQualityAnalysis(): Future[JsValue] = {
    val query = Posts.query.map(p => (p.upvotes, p.downvotes, p.commentsCount, p.featuredCommunity)).result

    db.run(query).map { posts =>
      val qualityData = posts.map { case (up, down, comments, featured) =>
        val total = up + down
        val likeRate = if (total > 0) (up.toDouble / total * 100).toInt else 0
        JsObject(
          "likeRate" -> JsNumber(likeRate),
          "comments" -> JsNumber(comments),
          "featured" -> JsBoolean(featured)
        )
      }

      JsObject("quality" -> JsArray(qualityData.toVector))
    }
  }

  /**
    * 获取社区规模分布（气泡图数据）
    */
  def getCommunitySizeDistribution(): Future[JsValue] = {
    val query = Communities.query
      .map(c => (c.name, c.subscriberCount, c.postsCount, c.commentsCount))
      .result

    db.run(query).map { results =>
      val communities = results.map { case (name, subs, posts, comments) =>
        JsObject(
          "name" -> JsString(name),
          "subscribers" -> JsNumber(subs),
          "posts" -> JsNumber(posts),
          "comments" -> JsNumber(comments)
        )
      }
      JsObject("communities" -> JsArray(communities.toVector))
    }
  }

  /**
    * 查询社区数据（用于数据查询页面）
    */
  def queryCommunities(limit: Int = 20): Future[JsValue] = {
    val query = Communities.query.take(limit).result

    db.run(query).map { communities =>
      val data = communities.map { c =>
        JsObject(
          "id" -> JsNumber(c.id),
          "lemmy_id" -> JsNumber(c.lemmyId),
          "name" -> JsString(c.name),
          "title" -> c.title.map(JsString(_)).getOrElse(JsNull),
          "subscribers" -> JsNumber(c.subscriberCount),
          "posts" -> JsNumber(c.postsCount),
          "comments" -> JsNumber(c.commentsCount),
          "active_day" -> JsNumber(c.usersActiveDay),
          "active_week" -> JsNumber(c.usersActiveWeek),
          "active_month" -> JsNumber(c.usersActiveMonth),
          "nsfw" -> JsBoolean(c.nsfw),
          "removed" -> JsBoolean(c.removed),
          "deleted" -> JsBoolean(c.deleted)
        )
      }
      JsObject("communities" -> JsArray(data.toVector))
    }
  }

  /**
    * 查询帖子数据（用于数据查询页面）
    */
  def queryPosts(limit: Int = 20): Future[JsValue] = {
    // 关联查询帖子和社区，获取社区名称
    val query = for {
      (post, community) <- Posts.query.take(limit) joinLeft Communities.query on (_.communityId === _.lemmyId)
    } yield (post, community.map(_.name))

    db.run(query.result).map { results =>
      val data = results.map { case (p, communityName) =>
        JsObject(
          "id" -> JsNumber(p.id),
          "lemmy_id" -> JsNumber(p.lemmyId),
          "community_id" -> JsNumber(p.communityId),
          "community_name" -> communityName.map(JsString(_)).getOrElse(JsNull),
          "author_id" -> p.authorId.map(JsNumber(_)).getOrElse(JsNull),
          "author_name" -> p.authorName.map(JsString(_)).getOrElse(JsNull),
          "title" -> JsString(p.title),
          "url" -> p.url.map(JsString(_)).getOrElse(JsNull),
          "thumbnail_url" -> p.thumbnailUrl.map(JsString(_)).getOrElse(JsNull),
          "score" -> JsNumber(p.score),
          "upvotes" -> JsNumber(p.upvotes),
          "downvotes" -> JsNumber(p.downvotes),
          "comments" -> JsNumber(p.commentsCount),
          "published_at" -> JsString(p.publishedAt.toString),
          "locked" -> JsBoolean(p.locked),
          "featured_community" -> JsBoolean(p.featuredCommunity),
          "featured_local" -> JsBoolean(p.featuredLocal),
          "nsfw" -> JsBoolean(p.nsfw),
          "removed" -> JsBoolean(p.removed),
          "deleted" -> JsBoolean(p.deleted)
        )
      }
      JsObject("posts" -> JsArray(data.toVector))
    }
  }
}
