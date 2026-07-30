package config

import com.typesafe.config.ConfigFactory

import scala.concurrent.duration._

final case class HttpConfig(host: String, port: Int)
final case class LemmyConfig(baseUrl: String, requestTimeout: FiniteDuration)
final case class MysqlConfig(
    url: String,
    user: String,
    password: String,
    driver: String,
    poolSize: Int
)
final case class RedisConfig(enabled: Boolean, host: String, port: Int)
final case class AppConfig(
    http: HttpConfig,
    lemmy: LemmyConfig,
    mysql: MysqlConfig,
    redis: RedisConfig
)

object AppConfig {
  private def requiredString(config: com.typesafe.config.Config, path: String, environmentVariable: String): String =
    Option(config.getString(path)).filter(_.trim.nonEmpty).getOrElse {
      throw new IllegalStateException(
        s"Missing required configuration '$path'. Set the $environmentVariable environment variable."
      )
    }

  def load(): AppConfig = {
    val root     = ConfigFactory.load()
    val app      = root.getConfig("app")
    val httpConf = app.getConfig("http")
    val lemmyConf = app.getConfig("lemmy")
    val mysqlConf = app.getConfig("mysql")
    val redisConf = app.getConfig("redis")

    val http = HttpConfig(
      host = httpConf.getString("host"),
      port = httpConf.getInt("port")
    )

    val lemmy = LemmyConfig(
      baseUrl = lemmyConf.getString("baseUrl"),
      requestTimeout = lemmyConf.getDuration("timeout").toMillis.millis
    )

    val mysql = MysqlConfig(
      url = requiredString(mysqlConf, "url", "MYSQL_URL"),
      user = requiredString(mysqlConf, "user", "MYSQL_USER"),
      password = requiredString(mysqlConf, "password", "MYSQL_PASSWORD"),
      driver = mysqlConf.getString("driver"),
      poolSize = mysqlConf.getInt("poolSize")
    )

    val redis = RedisConfig(
      enabled = redisConf.getBoolean("enabled"),
      host = redisConf.getString("host"),
      port = redisConf.getInt("port")
    )

    AppConfig(http, lemmy, mysql, redis)
  }
}
