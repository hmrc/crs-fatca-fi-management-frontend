package controllers

import com.github.tomakehurst.wiremock.client.WireMock.*
import controllers.actions.PrivateBetaAccess
import helpers.WireMockServerHandler
import models.UserAnswers
import org.jsoup.Jsoup
import org.scalatest.{Assertion, OptionValues, TryValues}
import org.scalatest.concurrent.{IntegrationPatience, ScalaFutures}
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.must.Matchers
import org.scalatestplus.play.guice.GuiceOneServerPerSuite
import pages.PrivateBetaAccessCodePage
import play.api.Application
import play.api.http.Status.{OK, SEE_OTHER}
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json
import play.api.libs.ws.*
import play.api.mvc.{Session, SessionCookieBaker}
import repositories.SessionRepository

import java.util.UUID

class PrivateBetaJourneyISpec
  extends AnyFreeSpec
    with Matchers
    with OptionValues
    with TryValues
    with ScalaFutures
    with IntegrationPatience
    with GuiceOneServerPerSuite
    with WireMockServerHandler {

  private val prefix          = "/manage-your-crs-and-fatca-financial-institutions"
  private val privateBetaPath = s"$prefix/private-beta"
  private val unavailablePath = s"$prefix/problem/service-unavailable"
  private val namePath        = s"$prefix/name"
  private val authPath        = "/auth/authorise"
  private val registrationUrl = "http://localhost/registration"
  private val password        = "password"

  override def fakeApplication(): Application =
    new GuiceApplicationBuilder()
      .configure(
        "microservice.services.auth.port" -> server.port(),
        "urls.register"                   -> registrationUrl,
        "features.privateBetaEnabled"     -> true,
        "features.privateBetaPass"        -> password,
        "auditing.enabled"                -> false
      )
      .build()

  private lazy val repository        = app.injector.instanceOf[SessionRepository]
  private lazy val privateBetaAccess = app.injector.instanceOf[PrivateBetaAccess]
  private lazy val ws                = app.injector.instanceOf[WSClient]

  private def request(path: String, cookies: Map[String, String]): WSRequest =
    ws.url(s"http://localhost:$port$path")
      .withFollowRedirects(false)
      .withHttpHeaders(
        "Accept" -> "text/html",
        "Cookie" -> cookies.map {
          case (name, value) => s"$name=$value"
        }.mkString("; ")
      )

  private def sessionCookies: Map[String, String] = {
    val session = Session(
      Map(
        "authToken" -> "Bearer integration-test",
        "sessionId" -> s"session-${UUID.randomUUID()}"
      )
    )

    val cookie = app.injector.instanceOf[SessionCookieBaker].encodeAsCookie(session)

    Map(cookie.name -> cookie.value)
  }

  private def withUser(enrolled: Boolean = true)(test: String => Assertion): Assertion = {
    val id = UUID.randomUUID().toString

    val enrolments =
      if (enrolled) {
        Json.arr(
          Json.obj(
            "key" -> "HMRC-FATCA-ORG",
            "identifiers" -> Json.arr(
              Json.obj(
                "key"   -> "FATCAID",
                "value" -> "123456789"
              )
            ),
            "state" -> "Activated"
          )
        )
      } else {
        Json.arr()
      }

    val auth = Json.obj(
      "internalId"     -> id,
      "affinityGroup"  -> "Organisation",
      "credentialRole" -> "User",
      "allEnrolments"  -> enrolments
    )

    server.stubFor(
      post(urlEqualTo(authPath))
        .willReturn(okJson(Json.stringify(auth)))
    )

    try test(id)
    finally {
      val _ = repository.clear(id).futureValue
      val _ = privateBetaAccess.clear(id).futureValue
    }
  }

  "Private beta FI Management journey" - {

    "must allow an enrolled user with a valid private beta password to access FI Management" in {
      withUser() {
        id =>
          val cookies = sessionCookies

          val response = request(s"$privateBetaPath?password=$password", cookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe routes.IndexController.onPageLoad().url

          val savedAnswers = repository.get(s"fi-private-beta-$id").futureValue.value

          savedAnswers.get(PrivateBetaAccessCodePage) mustBe Some(password)

          val nameResponse = request(namePath, cookies).get().futureValue

          nameResponse.status mustBe OK
      }
    }

    "must redirect an unregistered user with a valid private beta password to Registration" in {
      withUser(enrolled = false) {
        id =>
          val response = request(s"$privateBetaPath?password=$password", sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe s"$registrationUrl/private-beta?password=$password"

          repository.get(s"fi-private-beta-$id").futureValue mustBe None
      }
    }

    "must redirect to the service unavailable page when an incorrect password is supplied" in {
      withUser() {
        id =>
          val response = request(s"$privateBetaPath?password=incorrect", sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe unavailablePath

          repository.get(s"fi-private-beta-$id").futureValue mustBe None
      }
    }

    "must redirect to the service unavailable page when no password is supplied" in {
      withUser() {
        id =>
          val response = request(privateBetaPath, sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe unavailablePath

          repository.get(s"fi-private-beta-$id").futureValue mustBe None
      }
    }

    "must prevent an enrolled user without private beta access from accessing the index page directly" in {
      withUser() {
        _ =>
          val response = request(routes.IndexController.onPageLoad().url, sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe unavailablePath
      }
    }

    "must prevent a user without private beta access from accessing the add FI journey directly" in {
      withUser() {
        _ =>
          val response = request(namePath, sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe unavailablePath
      }
    }

    "must prevent a user with an outdated private beta password from accessing FI Management" in {
      withUser() {
        id =>
          val userAnswers = UserAnswers(s"fi-private-beta-$id")
            .set(PrivateBetaAccessCodePage, "previousPassword")
            .success.value

          repository.set(userAnswers).futureValue mustBe true

          val response = request(namePath, sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value mustBe unavailablePath
      }
    }

    "must display the service unavailable page without requiring private beta access" in {
      withUser() {
        _ =>
          val response = request(unavailablePath, sessionCookies).get().futureValue

          response.status mustBe OK

          Jsoup.parse(response.body).select("h1").text() mustBe
            "Sorry, you cannot access this service at the moment"
      }
    }

    "must clear private beta access when the user signs out" in {
      withUser() {
        id =>
          val cookies = sessionCookies

          val response = request(s"$privateBetaPath?password=$password", cookies).get().futureValue

          response.status mustBe SEE_OTHER

          repository.get(s"fi-private-beta-$id").futureValue.value
            .get(PrivateBetaAccessCodePage) mustBe Some(password)

          val signOutResponse = request(s"$prefix/account/sign-out", cookies).get().futureValue

          signOutResponse.status mustBe SEE_OTHER

          repository.get(s"fi-private-beta-$id").futureValue mustBe None
      }
    }

    "must allow an enrolled user to sign out without private beta access" in {
      withUser() {
        _ =>
          val response = request(s"$prefix/account/sign-out", sessionCookies).get().futureValue

          response.status mustBe SEE_OTHER
          response.header("Location").value must startWith(
            app.injector.instanceOf[config.FrontendAppConfig].signOutUrl
          )
      }
    }

    "must retain private beta access when FI Management user answers are cleared" in {
      withUser() {
        id =>
          val cookies = sessionCookies

          val response = request(s"$privateBetaPath?password=$password", cookies).get().futureValue

          response.status mustBe SEE_OTHER

          repository.set(UserAnswers(id)).futureValue mustBe true
          repository.clear(id).futureValue mustBe true

          val nameResponse = request(namePath, cookies).get().futureValue

          nameResponse.status mustBe OK
      }
    }
  }
}