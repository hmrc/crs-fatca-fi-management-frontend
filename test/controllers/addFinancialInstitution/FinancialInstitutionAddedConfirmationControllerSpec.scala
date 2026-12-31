/*
 * Copyright 2024 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package controllers.addFinancialInstitution

import base.SpecBase
import models.UserAnswers
import org.jsoup.Jsoup
import org.mockito.ArgumentMatchersSugar.any
import org.mockito.MockitoSugar.{reset, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatestplus.mockito.MockitoSugar.mock
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks.forAll
import pages.addFinancialInstitution.NameOfFinancialInstitutionPage
import pages.{ConfirmationEmailsPage, FiidPage}
import play.api.inject.bind
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import repositories.SessionRepository
import views.html.{FinancialInstitutionAddedConfirmationView, PageUnavailableView}

import scala.concurrent.Future

class FinancialInstitutionAddedConfirmationControllerSpec extends SpecBase with BeforeAndAfterEach {

  private val mockSessionRepository = mock[SessionRepository]

  private val firstUserEmail  = "firstuser@example.com"
  private val secondUserEmail = "seconduser@example.com"
  private val firstFiEmail    = "firstfi@example.com"
  private val secondFiEmail   = "secondfi@example.com"

  private val baseUserAnswers = emptyUserAnswers
    .withPage(NameOfFinancialInstitutionPage, fiName)
    .withPage(FiidPage, testFiid)

  private val expectedParagraph = s"You will need to provide the FI ID in every file you send to HMRC for $fiName."

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(mockSessionRepository)
  }

  private def verifyConfirmationPage(
    userAnswers: UserAnswers,
    expectedEmails: Option[String]
  ): Unit = {
    val application = applicationBuilder(userAnswers = Some(userAnswers))
      .overrides(bind[SessionRepository].toInstance(mockSessionRepository))
      .build()

    when(mockSessionRepository.clear(any())).thenReturn(Future.successful(true))
    when(mockSessionRepository.set(any[UserAnswers])).thenReturn(Future.successful(true))

    running(application) {
      val request = FakeRequest(GET, routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url)

      val result = route(application, request).value

      val view = application.injector.instanceOf[FinancialInstitutionAddedConfirmationView]

      status(result) mustEqual OK
      contentAsString(result) mustEqual view(fiName, testFiid, expectedEmails)(request, messages(application)).toString

      val document = Jsoup.parse(contentAsString(result))

      document.select("h1").text() mustBe "Financial institution added"
      document.select(".govuk-panel__body").text() must include(s"FI ID for $fiName")
      document.select(".govuk-panel__body").text() must include(testFiid)

      val paragraph = document.select("main p.govuk-body").first().text()

      expectedEmails match {
        case Some(emails) =>
          paragraph mustBe s"$expectedParagraph We have also sent a confirmation email to $emails."
        case None =>
          paragraph mustBe expectedParagraph
          document.text() must not include "We have also sent a confirmation email to"
      }

      document.text() must include("Back to manage your financial institutions")
      document.text() must include("Back to manage your CRS and FATCA reports")
    }
  }

  "FinancialInstitutionAddedConfirmationController" - {

    "must return OK and the correct view for a GET" in {
      forAll {
        (fiName: String) =>
          val userAnswers = emptyUserAnswers
            .withPage(NameOfFinancialInstitutionPage, fiName)
            .withPage(FiidPage, testFiid)

          val application = applicationBuilder(userAnswers = Some(userAnswers))
            .overrides(bind[SessionRepository].toInstance(mockSessionRepository))
            .build()

          when(mockSessionRepository.clear(any())).thenReturn(Future.successful(true))
          when(mockSessionRepository.set(any[UserAnswers])).thenReturn(Future.successful(true))

          running(application) {
            val request = FakeRequest(GET, routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url)

            val result = route(application, request).value

            val view = application.injector.instanceOf[FinancialInstitutionAddedConfirmationView]

            status(result) mustEqual OK
            contentAsString(result) mustEqual view(fiName, testFiid, None)(request, messages(application)).toString
          }
      }
    }

    "must display the first user email address when only one confirmation email was issued" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List(firstUserEmail))

      verifyConfirmationPage(
        userAnswers,
        Some(firstUserEmail)
      )
    }

    "must display the first user and first FI email addresses separated by and" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List(firstUserEmail, firstFiEmail))

      verifyConfirmationPage(
        userAnswers,
        Some(s"$firstUserEmail and $firstFiEmail")
      )
    }

    "must display both user email addresses when the FI is the registered business" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List(firstUserEmail, secondUserEmail))

      verifyConfirmationPage(
        userAnswers,
        Some(s"$firstUserEmail and $secondUserEmail")
      )
    }

    "must display two user email addresses and one FI email address with the correct punctuation" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List(firstUserEmail, secondUserEmail, firstFiEmail))

      verifyConfirmationPage(
        userAnswers,
        Some(s"$firstUserEmail, $secondUserEmail and $firstFiEmail")
      )
    }

    "must display one user email address and two FI email addresses with the correct punctuation" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List(firstUserEmail, firstFiEmail, secondFiEmail))

      verifyConfirmationPage(
        userAnswers,
        Some(s"$firstUserEmail, $firstFiEmail and $secondFiEmail")
      )
    }

    "must display all four email addresses in the correct order with commas and a final and" in {
      val userAnswers = baseUserAnswers
        .withPage(
          ConfirmationEmailsPage,
          List(firstUserEmail, secondUserEmail, firstFiEmail, secondFiEmail)
        )

      verifyConfirmationPage(
        userAnswers,
        Some(s"$firstUserEmail, $secondUserEmail, $firstFiEmail and $secondFiEmail")
      )
    }

    "must not display the email confirmation sentence when no confirmation emails were issued" in {
      val userAnswers = baseUserAnswers
        .withPage(ConfirmationEmailsPage, List.empty[String])

      verifyConfirmationPage(userAnswers, None)
    }

    "must not display the email confirmation sentence when ConfirmationEmailsPage is missing" in {
      verifyConfirmationPage(baseUserAnswers, None)
    }

    "must return the page unavailable view when the FI ID is missing" in {
      val userAnswers = emptyUserAnswers
        .withPage(NameOfFinancialInstitutionPage, fiName)
        .withPage(ConfirmationEmailsPage, List(firstUserEmail))

      val application = applicationBuilder(userAnswers = Some(userAnswers))
        .overrides(bind[SessionRepository].toInstance(mockSessionRepository))
        .build()

      running(application) {
        val request = FakeRequest(GET, routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url)

        val result = route(application, request).value

        val view = application.injector.instanceOf[PageUnavailableView]

        status(result) mustEqual OK
        contentAsString(result) mustEqual view(controllers.routes.IndexController.onPageLoad().url)(request, messages(application)).toString
      }
    }

    "must return OK and the there-is-a-problem view for a GET when unable to save user answers data" in {
      forAll {
        (fiName: String) =>
          val userAnswers = emptyUserAnswers
            .withPage(NameOfFinancialInstitutionPage, fiName)
            .withPage(FiidPage, testFiid)

          val application = applicationBuilder(userAnswers = Some(userAnswers))
            .overrides(bind[SessionRepository].toInstance(mockSessionRepository))
            .build()

          when(mockSessionRepository.clear(any())).thenReturn(Future.successful(true))
          when(mockSessionRepository.set(any[UserAnswers])).thenReturn(Future.successful(false))

          running(application) {
            val request = FakeRequest(GET, routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url)

            val result = route(application, request).value

            val view = application.injector.instanceOf[PageUnavailableView]

            status(result) mustEqual OK
            contentAsString(result) mustEqual view(controllers.routes.IndexController.onPageLoad().url)(request, messages(application)).toString
          }
      }
    }
  }

}
