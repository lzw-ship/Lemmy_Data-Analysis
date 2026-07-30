package lemmy

import akka.actor.typed.ActorSystem
import akka.http.scaladsl.Http
import akka.http.scaladsl.model._
import akka.http.scaladsl.settings.ConnectionPoolSettings
import akka.http.scaladsl.unmarshalling.Unmarshal
import org.slf4j.LoggerFactory

import scala.concurrent.duration.FiniteDuration
import scala.concurrent.{ExecutionContext, Future}

// ---- DTO 定义（只保留采集所需的字段，完整结构可按需扩展） ----

final case class LemmyCommunity(
    id: Long,
    name: String,
    title: String,
    description: Option[String],
    subscribers: Int
)

final case class LemmyPost(
    id: Long,
    communityId: Long,
    name: String,              // 标题
    body: Option[String],
    creatorName: Option[String],
    score: Int,
    comments: Int,
    published: String          // ISO 时间字符串
)

/**
  * 最小 Lemmy API 客户端示例：
  * 这里只演示调用 /api/v3/site 接口，后续可以按同样方式扩展为
  * 获取社区列表、帖子列表等。
  */
class LemmyClient(
    baseUrl: String,
    requestTimeout: FiniteDuration
)(implicit system: ActorSystem[Nothing], ec: ExecutionContext) {

  private val logger        = LoggerFactory.getLogger(getClass)
  private val http          = Http(system)
  private val poolSettings  = ConnectionPoolSettings(system).withIdleTimeout(requestTimeout)

  /** 调用 /api/v3/site，获取站点基本信息（原始 JSON 字符串） */
  def getSiteInfo(): Future[String] = {
    val uri     = s"$baseUrl/api/v3/site"
    val request = HttpRequest(HttpMethods.GET, uri = uri)

    http
      .singleRequest(request, settings = poolSettings)
      .flatMap { resp =>
        resp.status match {
          case StatusCodes.OK =>
            Unmarshal(resp.entity).to[String]
          case other =>
            Unmarshal(resp.entity).to[String].map { body =>
              s"""{"error":"Lemmy API error","status":${other.intValue()},"body":$body}"""
            }
        }
      }
  }

  /** 获取社区列表（分页），返回 JSON 字符串，由上层解析 */
  def listCommunities(page: Int, limit: Int): Future[String] = {
    val uri = s"$baseUrl/api/v3/community/list?type_=All&page=$page&limit=$limit&sort=TopDay"
    logger.debug(s"Fetching communities: $uri")
    singleGet(uri)
  }

  /** 获取某个社区的帖子列表（分页），返回 JSON 字符串，由上层解析 */
  def listPostsByCommunity(communityId: Long, page: Int, limit: Int): Future[String] = {
    val uri = s"$baseUrl/api/v3/post/list?community_id=$communityId&page=$page&limit=$limit&sort=New"
    logger.debug(s"Fetching posts for community $communityId: $uri")
    singleGet(uri)
  }

  private def singleGet(uri: String): Future[String] = {
    val request = HttpRequest(HttpMethods.GET, uri = uri)
    http
      .singleRequest(request, settings = poolSettings)
      .flatMap { resp =>
        resp.status match {
          case StatusCodes.OK =>
            logger.debug(s"Successfully fetched: $uri")
            Unmarshal(resp.entity).to[String]
          case other =>
            Unmarshal(resp.entity).to[String].flatMap { body =>
              val errorMsg = s"Lemmy GET $uri failed, status=${other.intValue()}, body=$body"
              logger.error(errorMsg)
              Future.failed(new RuntimeException(errorMsg))
            }
        }
      }.recoverWith {
        case ex: Exception =>
          logger.error(s"Exception during GET request to $uri", ex)
          Future.failed(ex)
      }
  }
}
