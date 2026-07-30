package api

import akka.http.scaladsl.marshallers.sprayjson.SprayJsonSupport
import akka.http.scaladsl.marshalling.{Marshaller, ToEntityMarshaller}
import akka.http.scaladsl.model.{ContentTypes, HttpEntity}
import spray.json._

final case class TimeSeriesPoint(date: String, count: Int)
final case class PostsPerDayResponse(points: Seq[TimeSeriesPoint])
final case class DbStats(communities: Long, posts: Long)

trait JsonSupport extends SprayJsonSupport with DefaultJsonProtocol {
  implicit val timeSeriesPointFormat: RootJsonFormat[TimeSeriesPoint]          = jsonFormat2(TimeSeriesPoint)
  implicit val postsPerDayResponseFormat: RootJsonFormat[PostsPerDayResponse]  = jsonFormat1(PostsPerDayResponse)
  implicit val dbStatsFormat: RootJsonFormat[DbStats]                          = jsonFormat2(DbStats)

  // 添加 JsValue 的序列化支持
  implicit val jsValueMarshaller: ToEntityMarshaller[JsValue] =
    Marshaller.opaque { jsValue =>
      HttpEntity(ContentTypes.`application/json`, jsValue.compactPrint)
    }
}
