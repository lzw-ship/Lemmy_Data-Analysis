package db.tables

import slick.jdbc.MySQLProfile.api._
import java.time.LocalDateTime

final case class CommunityRecord(
    id: Long = 0L,
    lemmyId: Long,
    name: String,
    title: Option[String],
    description: Option[String],
    subscriberCount: Int,
    postsCount: Int,
    commentsCount: Int,
    usersActiveDay: Int,
    usersActiveWeek: Int,
    usersActiveMonth: Int,
    published: Option[LocalDateTime],
    updated: Option[LocalDateTime],
    nsfw: Boolean,
    removed: Boolean,
    deleted: Boolean,
    createdAt: LocalDateTime
)

final case class PostRecord(
    id: Long = 0L,
    lemmyId: Long,
    communityId: Long,
    authorId: Option[Long],
    authorName: Option[String],
    title: String,
    bodySummary: Option[String],
    url: Option[String],
    thumbnailUrl: Option[String],
    score: Int,
    upvotes: Int,
    downvotes: Int,
    commentsCount: Int,
    publishedAt: LocalDateTime,
    updated: Option[LocalDateTime],
    deleted: Boolean,
    removed: Boolean,
    locked: Boolean,
    featuredCommunity: Boolean,
    featuredLocal: Boolean,
    nsfw: Boolean
)

class CommunityTable(tag: Tag) extends Table[CommunityRecord](tag, "community") {
  def id                = column[Long]("id", O.PrimaryKey, O.AutoInc)
  def lemmyId           = column[Long]("lemmy_id", O.Unique)
  def name              = column[String]("name")
  def title             = column[Option[String]]("title")
  def description       = column[Option[String]]("description")
  def subscriberCount   = column[Int]("subscriber_count", O.Default(0))
  def postsCount        = column[Int]("posts_count", O.Default(0))
  def commentsCount     = column[Int]("comments_count", O.Default(0))
  def usersActiveDay    = column[Int]("users_active_day", O.Default(0))
  def usersActiveWeek   = column[Int]("users_active_week", O.Default(0))
  def usersActiveMonth  = column[Int]("users_active_month", O.Default(0))
  def published         = column[Option[LocalDateTime]]("published")
  def updated           = column[Option[LocalDateTime]]("updated")
  def nsfw              = column[Boolean]("nsfw", O.Default(false))
  def removed           = column[Boolean]("removed", O.Default(false))
  def deleted           = column[Boolean]("deleted", O.Default(false))
  def createdAt         = column[LocalDateTime]("created_at", O.Default(LocalDateTime.now()))

  def * = (id, lemmyId, name, title, description, subscriberCount, postsCount, commentsCount,
           usersActiveDay, usersActiveWeek, usersActiveMonth, published, updated,
           nsfw, removed, deleted, createdAt).mapTo[CommunityRecord]
}

class PostTable(tag: Tag) extends Table[PostRecord](tag, "post") {
  def id                = column[Long]("id", O.PrimaryKey, O.AutoInc)
  def lemmyId           = column[Long]("lemmy_id", O.Unique)
  def communityId       = column[Long]("community_id")
  def authorId          = column[Option[Long]]("author_id")
  def authorName        = column[Option[String]]("author_name")
  def title             = column[String]("title")
  def bodySummary       = column[Option[String]]("body_summary")
  def url               = column[Option[String]]("url")
  def thumbnailUrl      = column[Option[String]]("thumbnail_url")
  def score             = column[Int]("score", O.Default(0))
  def upvotes           = column[Int]("upvotes", O.Default(0))
  def downvotes         = column[Int]("downvotes", O.Default(0))
  def commentsCount     = column[Int]("comments_count", O.Default(0))
  def publishedAt       = column[LocalDateTime]("published_at")
  def updated           = column[Option[LocalDateTime]]("updated")
  def deleted           = column[Boolean]("deleted", O.Default(false))
  def removed           = column[Boolean]("removed", O.Default(false))
  def locked            = column[Boolean]("locked", O.Default(false))
  def featuredCommunity = column[Boolean]("featured_community", O.Default(false))
  def featuredLocal     = column[Boolean]("featured_local", O.Default(false))
  def nsfw              = column[Boolean]("nsfw", O.Default(false))

  def * =
    (id, lemmyId, communityId, authorId, authorName, title, bodySummary, url, thumbnailUrl,
     score, upvotes, downvotes, commentsCount, publishedAt, updated,
     deleted, removed, locked, featuredCommunity, featuredLocal, nsfw)
      .mapTo[PostRecord]
}

object Communities {
  val query = TableQuery[CommunityTable]
}

object Posts {
  val query = TableQuery[PostTable]
}
