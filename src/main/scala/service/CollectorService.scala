package service

import db.DatabaseModule
import db.tables.{Communities, CommunityRecord, PostRecord, Posts}
import lemmy.LemmyClient
import spray.json._
import slick.jdbc.MySQLProfile.api._
import org.slf4j.LoggerFactory

import scala.concurrent.{ExecutionContext, Future}
import java.time.{LocalDateTime, OffsetDateTime}
import scala.util.{Failure, Success}

/**
  * 简单的数据采集服务：
  *  - 分页拉取社区列表
  *  - 对每个社区分页拉取帖子列表
  *  - 使用 Slick 写入 / 更新 MySQL
  *
  * 注意：当前实现没有做非常激进的并发控制，后续可以用 Akka Streams 做流式采集优化。
  */
class CollectorService(lemmyClient: LemmyClient, dbModule: DatabaseModule)(implicit ec: ExecutionContext) {

  import CollectorService._

  private val logger = LoggerFactory.getLogger(getClass)
  private val db = dbModule.db

  /** 采集结果统计 */
  case class CollectResult(
    communitiesInserted: Int = 0,
    communitiesUpdated: Int = 0,
    postsInserted: Int = 0,
    postsUpdated: Int = 0
  ) {
    def totalCommunities: Int = communitiesInserted + communitiesUpdated
    def totalPosts: Int = postsInserted + postsUpdated
    def isSuccess: Boolean = totalCommunities > 0 || totalPosts > 0

    def +(other: CollectResult): CollectResult = CollectResult(
      communitiesInserted + other.communitiesInserted,
      communitiesUpdated + other.communitiesUpdated,
      postsInserted + other.postsInserted,
      postsUpdated + other.postsUpdated
    )
  }

  /** 对外：一次性采集若干页社区及其帖子，主要用于演示与测试 */
  def collectOnce(communityPages: Int = 2, postsPagesPerCommunity: Int = 2, pageSize: Int = 20): Future[String] = {
    logger.info(s"Starting data collection: communityPages=$communityPages, postsPagesPerCommunity=$postsPagesPerCommunity, pageSize=$pageSize")

    val result = for {
      communities       <- fetchCommunities(communityPages, pageSize)
      _                 =  logger.info(s"Fetched ${communities.size} communities from API")
      communityResult   <- upsertCommunities(communities)
      postsResult       <- collectPostsForCommunitiesWithCount(communities, postsPagesPerCommunity, pageSize)
    } yield {
      val finalResult = communityResult + postsResult
      logger.info(s"Collection result: communities=${finalResult.totalCommunities}, posts=${finalResult.totalPosts}")
      if (finalResult.isSuccess) "采集成功" else "采集失败：没有数据写入"
    }

    // 基于数据库写入结果判断成功与否
    val safeResult = result.recover {
      case ex: Exception =>
        logger.error("Data collection encountered an error", ex)
        s"采集失败：${ex.getMessage}"
    }

    safeResult.onComplete {
      case Success(msg) => logger.info(s"Data collection completed: $msg")
      case Failure(ex) => logger.error("Data collection failed unexpectedly", ex)
    }

    safeResult
  }

  private def fetchCommunities(pages: Int, limit: Int): Future[Seq[SimpleCommunity]] = {
    val futures = (1 to pages).map { page =>
      logger.info(s"Fetching communities page $page")
      lemmyClient.listCommunities(page, limit).map { json =>
        val communities = parseCommunities(json)
        logger.info(s"Parsed ${communities.size} communities from page $page")
        communities
      }.recover {
        case ex: Exception =>
          logger.error(s"Failed to fetch communities page $page", ex)
          Seq.empty
      }
    }
    Future.sequence(futures).map(_.flatten)
  }

  private def collectPostsForCommunitiesWithCount(
      communities: Seq[SimpleCommunity],
      pagesPerCommunity: Int,
      limit: Int
  ): Future[CollectResult] = {
    logger.info(s"Collecting posts for ${communities.size} communities")
    val tasks = communities.map { c =>
      logger.info(s"Fetching posts for community: ${c.name} (id=${c.id})")
      val postFutures = (1 to pagesPerCommunity).map { page =>
        lemmyClient.listPostsByCommunity(c.id, page, limit).map { json =>
          val posts = parsePosts(json, c.id)
          logger.info(s"Parsed ${posts.size} posts from community ${c.name}, page $page")
          posts
        }.recover {
          case ex: Exception =>
            logger.error(s"Failed to fetch posts for community ${c.name}, page $page", ex)
            Seq.empty
        }
      }
      Future
        .sequence(postFutures)
        .map(_.flatten)
        .flatMap { posts =>
          logger.info(s"Upserting ${posts.size} posts for community ${c.name}")
          upsertPosts(posts)
        }
    }
    Future.sequence(tasks).map(_.foldLeft(CollectResult())(_ + _))
  }

  private def upsertCommunities(communities: Seq[SimpleCommunity]): Future[CollectResult] = {
    if (communities.isEmpty) {
      logger.warn("No communities to upsert")
      Future.successful(CollectResult())
    } else {
      logger.info(s"Upserting ${communities.size} communities to database")
      // 每条记录返回 (inserted: Int, updated: Int)
      val actions = DBIO.sequence(
        communities.map { c =>
          val q = Communities.query.filter(_.lemmyId === c.id)
          q.result.headOption.flatMap {
            case Some(existing) =>
              q.update(
                existing.copy(
                  name = c.name,
                  title = Some(c.title),
                  description = c.description,
                  subscriberCount = c.subscribers,
                  postsCount = c.postsCount,
                  commentsCount = c.commentsCount,
                  usersActiveDay = c.usersActiveDay,
                  usersActiveWeek = c.usersActiveWeek,
                  usersActiveMonth = c.usersActiveMonth,
                  published = c.published,
                  updated = c.updated,
                  nsfw = c.nsfw,
                  removed = c.removed,
                  deleted = c.deleted
                )
              ).map(affected => (0, if (affected > 0) 1 else 0)) // (inserted, updated)
            case None =>
              (Communities.query += CommunityRecord(
                lemmyId = c.id,
                name = c.name,
                title = Some(c.title),
                description = c.description,
                subscriberCount = c.subscribers,
                postsCount = c.postsCount,
                commentsCount = c.commentsCount,
                usersActiveDay = c.usersActiveDay,
                usersActiveWeek = c.usersActiveWeek,
                usersActiveMonth = c.usersActiveMonth,
                published = c.published,
                updated = c.updated,
                nsfw = c.nsfw,
                removed = c.removed,
                deleted = c.deleted,
                createdAt = LocalDateTime.now()
              )).map(affected => (if (affected > 0) 1 else 0, 0)) // (inserted, updated)
          }
        }
      )
      db.run(actions.transactionally).map { results =>
        val (inserted, updated) = results.foldLeft((0, 0)) { case ((i, u), (ni, nu)) => (i + ni, u + nu) }
        logger.info(s"Communities: inserted=$inserted, updated=$updated")
        CollectResult(communitiesInserted = inserted, communitiesUpdated = updated)
      }.recover {
        case ex: Exception =>
          logger.error("Failed to upsert communities", ex)
          CollectResult() // 返回空结果而非抛异常，让调用方知道没有数据写入
      }
    }
  }

  private def upsertPosts(posts: Seq[SimplePost]): Future[CollectResult] = {
    if (posts.isEmpty) {
      logger.debug("No posts to upsert")
      Future.successful(CollectResult())
    } else {
      logger.info(s"Upserting ${posts.size} posts to database")
      // 每条记录返回 (inserted: Int, updated: Int)
      val actions = DBIO.sequence(
        posts.map { p =>
          val q = Posts.query.filter(_.lemmyId === p.id)
          q.result.headOption.flatMap {
            case Some(existing) =>
              q.update(
                existing.copy(
                  communityId = p.communityId,
                  authorId = p.authorId,
                  authorName = p.authorName,
                  title = p.name,
                  bodySummary = p.body.map(_.take(500)),
                  url = p.url,
                  thumbnailUrl = p.thumbnailUrl,
                  score = p.score,
                  upvotes = p.upvotes,
                  downvotes = p.downvotes,
                  commentsCount = p.comments,
                  publishedAt = p.published,
                  updated = p.updated,
                  deleted = p.deleted,
                  removed = p.removed,
                  locked = p.locked,
                  featuredCommunity = p.featuredCommunity,
                  featuredLocal = p.featuredLocal,
                  nsfw = p.nsfw
                )
              ).map(affected => (0, if (affected > 0) 1 else 0)) // (inserted, updated)
            case None =>
              (Posts.query += PostRecord(
                lemmyId = p.id,
                communityId = p.communityId,
                authorId = p.authorId,
                authorName = p.authorName,
                title = p.name,
                bodySummary = p.body.map(_.take(500)),
                url = p.url,
                thumbnailUrl = p.thumbnailUrl,
                score = p.score,
                upvotes = p.upvotes,
                downvotes = p.downvotes,
                commentsCount = p.comments,
                publishedAt = p.published,
                updated = p.updated,
                deleted = p.deleted,
                removed = p.removed,
                locked = p.locked,
                featuredCommunity = p.featuredCommunity,
                featuredLocal = p.featuredLocal,
                nsfw = p.nsfw
              )).map(affected => (if (affected > 0) 1 else 0, 0)) // (inserted, updated)
          }
        }
      )
      db.run(actions.transactionally).map { results =>
        val (inserted, updated) = results.foldLeft((0, 0)) { case ((i, u), (ni, nu)) => (i + ni, u + nu) }
        logger.info(s"Posts: inserted=$inserted, updated=$updated")
        CollectResult(postsInserted = inserted, postsUpdated = updated)
      }.recover {
        case ex: Exception =>
          logger.error("Failed to upsert posts", ex)
          CollectResult() // 返回空结果而非抛异常
      }
    }
  }
}

object CollectorService extends DefaultJsonProtocol {

  // 只解析我们关心的字段
  final case class SimpleCommunity(
      id: Long,
      name: String,
      title: String,
      description: Option[String],
      subscribers: Int,
      postsCount: Int,
      commentsCount: Int,
      usersActiveDay: Int,
      usersActiveWeek: Int,
      usersActiveMonth: Int,
      published: Option[LocalDateTime],
      updated: Option[LocalDateTime],
      nsfw: Boolean,
      removed: Boolean,
      deleted: Boolean
  )

  final case class SimplePost(
      id: Long,
      communityId: Long,
      authorId: Option[Long],
      authorName: Option[String],
      name: String,
      body: Option[String],
      url: Option[String],
      thumbnailUrl: Option[String],
      score: Int,
      upvotes: Int,
      downvotes: Int,
      comments: Int,
      published: LocalDateTime,
      updated: Option[LocalDateTime],
      deleted: Boolean,
      removed: Boolean,
      locked: Boolean,
      featuredCommunity: Boolean,
      featuredLocal: Boolean,
      nsfw: Boolean
  )

  /** 解析 /community/list 的 JSON */
  def parseCommunities(json: String): Seq[SimpleCommunity] = {
    val jsValue = json.parseJson
    // 实际结构：{ "communities": [ { "community": {...}, "counts": {...} }, ... ] }
    val communities = jsValue.asJsObject.fields.getOrElse("communities", JsArray.empty).convertTo[JsArray]

    communities.elements.flatMap { elem =>
      val obj           = elem.asJsObject
      // 直接获取 community 和 counts，不需要 community_view 包装
      val communityObj  = obj.fields.getOrElse("community", JsObject.empty).asJsObject
      val countsObj     = obj.fields.getOrElse("counts", JsObject.empty).asJsObject

      val id               = communityObj.fields.get("id").flatMap(toLongOpt)
      val name             = communityObj.fields.get("name").flatMap(toStringOpt)
      val title            = communityObj.fields.get("title").flatMap(toStringOpt)
      val description      = communityObj.fields.get("description").flatMap(toStringOpt)
      val published        = communityObj.fields.get("published").flatMap(toStringOpt).map(parseDateTime)
      val updated          = communityObj.fields.get("updated").flatMap(toStringOpt).map(parseDateTime)
      val nsfw             = communityObj.fields.get("nsfw").exists(toBoolOpt)
      val removed          = communityObj.fields.get("removed").exists(toBoolOpt)
      val deleted          = communityObj.fields.get("deleted").exists(toBoolOpt)

      val subscribers      = countsObj.fields.get("subscribers").flatMap(toIntOpt).getOrElse(0)
      val postsCount       = countsObj.fields.get("posts").flatMap(toIntOpt).getOrElse(0)
      val commentsCount    = countsObj.fields.get("comments").flatMap(toIntOpt).getOrElse(0)
      val usersActiveDay   = countsObj.fields.get("users_active_day").flatMap(toIntOpt).getOrElse(0)
      val usersActiveWeek  = countsObj.fields.get("users_active_week").flatMap(toIntOpt).getOrElse(0)
      val usersActiveMonth = countsObj.fields.get("users_active_month").flatMap(toIntOpt).getOrElse(0)

      (id, name, title) match {
        case (Some(cid), Some(n), Some(t)) =>
          Some(SimpleCommunity(cid, n, t, description, subscribers, postsCount, commentsCount,
                               usersActiveDay, usersActiveWeek, usersActiveMonth,
                               published, updated, nsfw, removed, deleted))
        case _ => None
      }
    }
  }

  /** 解析 /post/list 的 JSON */
  def parsePosts(json: String, communityId: Long): Seq[SimplePost] = {
    val jsValue = json.parseJson
    // 实际结构：{ "posts": [ { "post": {...}, "creator": {...}, "counts": {...} }, ... ] }
    val posts = jsValue.asJsObject.fields.getOrElse("posts", JsArray.empty).convertTo[JsArray]

    posts.elements.flatMap { elem =>
      val obj      = elem.asJsObject
      // 直接获取 post、creator 和 counts，不需要 post_view 包装
      val postObj  = obj.fields.getOrElse("post", JsObject.empty).asJsObject
      val creator  = obj.fields.get("creator").map(_.asJsObject)
      val counts   = obj.fields.getOrElse("counts", JsObject.empty).asJsObject

      val id                = postObj.fields.get("id").flatMap(toLongOpt)
      val name              = postObj.fields.get("name").flatMap(toStringOpt)
      val body              = postObj.fields.get("body").flatMap(toStringOpt)
      val url               = postObj.fields.get("url").flatMap(toStringOpt)
      val thumbnailUrl      = postObj.fields.get("thumbnail_url").flatMap(toStringOpt)
      val publishedStr      = postObj.fields.get("published").flatMap(toStringOpt)
      val updatedStr        = postObj.fields.get("updated").flatMap(toStringOpt)
      val deleted           = postObj.fields.get("deleted").exists(toBoolOpt)
      val removed           = postObj.fields.get("removed").exists(toBoolOpt)
      val locked            = postObj.fields.get("locked").exists(toBoolOpt)
      val featuredCommunity = postObj.fields.get("featured_community").exists(toBoolOpt)
      val featuredLocal     = postObj.fields.get("featured_local").exists(toBoolOpt)
      val nsfw              = postObj.fields.get("nsfw").exists(toBoolOpt)

      val authorId          = creator.flatMap(_.fields.get("id")).flatMap(toLongOpt)
      val creatorName       = creator.flatMap(_.fields.get("name")).flatMap(toStringOpt)

      val score             = counts.fields.get("score").flatMap(toIntOpt).getOrElse(0)
      val upvotes           = counts.fields.get("upvotes").flatMap(toIntOpt).getOrElse(0)
      val downvotes         = counts.fields.get("downvotes").flatMap(toIntOpt).getOrElse(0)
      val comments          = counts.fields.get("comments").flatMap(toIntOpt).getOrElse(0)

      (id, name, publishedStr) match {
        case (Some(pid), Some(nm), Some(publishedText)) =>
          val published = parseDateTime(publishedText)
          val updated = updatedStr.map(parseDateTime)
          Some(
            SimplePost(
              id = pid,
              communityId = communityId,
              authorId = authorId,
              authorName = creatorName,
              name = nm,
              body = body,
              url = url,
              thumbnailUrl = thumbnailUrl,
              score = score,
              upvotes = upvotes,
              downvotes = downvotes,
              comments = comments,
              published = published,
              updated = updated,
              deleted = deleted,
              removed = removed,
              locked = locked,
              featuredCommunity = featuredCommunity,
              featuredLocal = featuredLocal,
              nsfw = nsfw
            )
          )
        case _ => None
      }
    }
  }

  private def toLongOpt(v: JsValue): Option[Long] = v match {
    case JsNumber(n) => Some(n.toLongExact)
    case JsString(s) => scala.util.Try(s.toLong).toOption
    case _           => None
  }

  private def toIntOpt(v: JsValue): Option[Int] = v match {
    case JsNumber(n) => Some(n.toIntExact)
    case JsString(s) => scala.util.Try(s.toInt).toOption
    case _           => None
  }

  private def toStringOpt(v: JsValue): Option[String] = v match {
    case JsString(s) => Some(s)
    case _           => None
  }

  private def toBoolOpt(v: JsValue): Boolean = v match {
    case JsBoolean(b) => b
    case JsTrue       => true
    case JsFalse      => false
    case _            => false
  }

  private def parseDateTime(text: String): LocalDateTime = {
    // Lemmy 通常是 ISO8601 带时区，先按 OffsetDateTime 解析再转本地时间
    scala.util
      .Try(OffsetDateTime.parse(text).toLocalDateTime)
      .getOrElse(LocalDateTime.now())
  }
}
