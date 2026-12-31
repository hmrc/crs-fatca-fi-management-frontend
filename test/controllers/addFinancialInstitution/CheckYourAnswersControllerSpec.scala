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
import controllers.routes
import generators.{ModelGenerators, UserAnswersGenerator}
import models.UserAnswers
import navigation.{FakeNavigator, Navigator}
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.{never, reset, times, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatestplus.mockito.MockitoSugar._
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks.forAll
import pages.addFinancialInstitution._
import pages.{ConfirmationEmailsPage, FiidPage}
import play.api.i18n.Messages
import play.api.inject.bind
import play.api.mvc.Call
import play.api.test.FakeRequest
import play.api.test.Helpers._
import repositories.{ChangeUserAnswersRepository, SessionRepository}
import services.{AddedFinancialInstitution, FinancialInstitutionsService}
import uk.gov.hmrc.http.HeaderCarrier
import viewmodels.govuk.SummaryListFluency

import scala.concurrent.{ExecutionContext, Future}

class CheckYourAnswersControllerSpec extends SpecBase with SummaryListFluency with ModelGenerators with UserAnswersGenerator with BeforeAndAfterEach {

  implicit val mockMessages: Messages = mock[Messages]

  private val mockService                     = mock[FinancialInstitutionsService]
  private val mockChangeUserAnswersRepository = mock[ChangeUserAnswersRepository]
  private val mockSessionRepository           = mock[SessionRepository]

  override def beforeEach(): Unit = {
    reset(mockService)
    reset(mockChangeUserAnswersRepository)
    reset(mockSessionRepository)
    super.beforeEach()
  }

  "Check Your Answers Controller" - {

    "onPageLoad" - {

      "must return OK and the correct view for a GET" in {
        def onwardRoute: Call = Call("GET", "/foo")

        forAll(fiNotRegistered.arbitrary) {
          (userAnswers: UserAnswers) =>
            val application = applicationBuilder(userAnswers = Option(userAnswers))
              .overrides(
                bind[Navigator].toInstance(new FakeNavigator(onwardRoute))
              )
              .build()

            running(application) {
              val request = FakeRequest(GET, controllers.addFinancialInstitution.routes.CheckYourAnswersController.onPageLoad().url)

              val result = route(application, request).value

              status(result) mustEqual OK
            }
        }
      }
    }

    "must redirect to pageUnavailable page for a GET when the user answers is empty" in {
      val application = applicationBuilder(userAnswers = Option(emptyUserAnswers)).build()

      running(application) {
        val request = FakeRequest(GET, controllers.addFinancialInstitution.routes.CheckYourAnswersController.onPageLoad().url)

        val result = route(application, request).value

        status(result) mustEqual SEE_OTHER
        redirectLocation(result).value mustEqual controllers.routes.PageUnavailableController.onPageLoad.url
      }
    }

    "redirect to Missing Information when missing some UserAnswers for individual with id" in {
      def onwardRoute: Call = Call("GET", "/foo")

      forAll(fiNotRegisteredMissingAnswers.arbitrary) {
        (userAnswers: UserAnswers) =>
          val application = applicationBuilder(userAnswers = Option(userAnswers))
            .overrides(
              bind[Navigator].toInstance(new FakeNavigator(onwardRoute))
            )
            .build()

          running(application) {
            val request = FakeRequest(GET, controllers.addFinancialInstitution.routes.CheckYourAnswersController.onPageLoad().url)

            val result = route(application, request).value

            status(result) mustEqual SEE_OTHER
            redirectLocation(result).value mustBe routes.SomeInformationMissingController.onPageLoad().url
          }
      }
    }

    "must redirect to Journey Recovery for a GET if no existing data is found" in {

      val application = applicationBuilder(userAnswers = None).build()

      running(application) {
        val request = FakeRequest(GET, controllers.addFinancialInstitution.routes.CheckYourAnswersController.onPageLoad().url)

        val result = route(application, request).value

        status(result) mustEqual SEE_OTHER
        redirectLocation(result).value mustEqual controllers.routes.JourneyRecoveryController.onPageLoad().url
      }
    }

    "confirmAndAdd" - {

      val someUserAnswers = emptyUserAnswers
        .withPage(NameOfFinancialInstitutionPage, "test")
        .withPage(HaveGIINPage, false)
        .withPage(SelectedAddressLookupPage, testAddressLookup)
        .withPage(IsThisAddressPage, true)
        .withPage(FirstContactNamePage, "MrTest")
        .withPage(FirstContactEmailPage, "MrTest@test.com")
        .withPage(FirstContactHavePhonePage, false)
        .withPage(SecondContactExistsPage, false)

      "must redirect to error page when an exception is thrown" in {

        when(mockService.addFinancialInstitution(any[String](), any[UserAnswers]())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.failed(new Exception("Something went wrong")))

        val application = applicationBuilder(userAnswers = Some(someUserAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockService),
            bind[SessionRepository].toInstance(mockSessionRepository),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository)
          )
          .build()

        running(application) {
          val request = FakeRequest(POST, controllers.addFinancialInstitution.routes.CheckYourAnswersController.confirmAndAdd().url)
          val result  = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual routes.JourneyRecoveryController.onPageLoad().url

          verify(mockSessionRepository, never()).set(any[UserAnswers]())
          verify(mockChangeUserAnswersRepository, never()).clear(any())
        }
      }

      "must save the FI ID and confirmation email addresses for one user contact and one FI contact and redirect to the confirmation page" in {
        val confirmationEmails = List("user@example.com", "MrTest@test.com")

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockService.addFinancialInstitution(any[String](), any[UserAnswers]())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(someUserAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockService),
            bind[SessionRepository].toInstance(mockSessionRepository),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository)
          )
          .build()

        running(application) {
          val request = FakeRequest(POST, controllers.addFinancialInstitution.routes.CheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual controllers.addFinancialInstitution.routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url

          val answersCaptor = ArgumentCaptor.forClass(classOf[UserAnswers])

          verify(mockSessionRepository, times(1)).set(answersCaptor.capture())
          verify(mockChangeUserAnswersRepository, times(1)).clear(any())

          val savedAnswers = answersCaptor.getValue

          savedAnswers.get(FiidPage) mustBe Some(testFiid)
          savedAnswers.get(ConfirmationEmailsPage) mustBe Some(confirmationEmails)
        }
      }

      "must save all four confirmation email addresses in the correct order when both user and FI contacts are provided" in {
        val confirmationEmails = List(
          "firstuser@example.com",
          "seconduser@example.com",
          "MrTest@test.com",
          "secondfi@example.com"
        )

        val answersWithSecondContact = someUserAnswers
          .withPage(SecondContactExistsPage, true)
          .withPage(SecondContactNamePage, "Second Contact")
          .withPage(SecondContactEmailPage, "secondfi@example.com")
          .withPage(SecondContactCanWePhonePage, false)

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockService.addFinancialInstitution(any[String](), any[UserAnswers]())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(answersWithSecondContact))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockService),
            bind[SessionRepository].toInstance(mockSessionRepository),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository)
          )
          .build()

        running(application) {
          val request = FakeRequest(POST, controllers.addFinancialInstitution.routes.CheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual controllers.addFinancialInstitution.routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url

          val answersCaptor = ArgumentCaptor.forClass(classOf[UserAnswers])

          verify(mockSessionRepository, times(1)).set(answersCaptor.capture())
          verify(mockChangeUserAnswersRepository, times(1)).clear(any())

          val savedAnswers = answersCaptor.getValue

          savedAnswers.get(FiidPage) mustBe Some(testFiid)
          savedAnswers.get(ConfirmationEmailsPage) mustBe Some(confirmationEmails)
        }
      }

      "must save the FI ID and an empty confirmation email list when no emails were issued" in {
        val confirmationEmails = List.empty[String]

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockService.addFinancialInstitution(any[String](), any[UserAnswers]())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(someUserAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockService),
            bind[SessionRepository].toInstance(mockSessionRepository),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository)
          )
          .build()

        running(application) {
          val request = FakeRequest(POST, controllers.addFinancialInstitution.routes.CheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual controllers.addFinancialInstitution.routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url

          val answersCaptor = ArgumentCaptor.forClass(classOf[UserAnswers])

          verify(mockSessionRepository, times(1)).set(answersCaptor.capture())
          verify(mockChangeUserAnswersRepository, times(1)).clear(any())

          val savedAnswers = answersCaptor.getValue

          savedAnswers.get(FiidPage) mustBe Some(testFiid)
          savedAnswers.get(ConfirmationEmailsPage) mustBe Some(List.empty[String])
        }
      }

      "must redirect to pageUnavailable page for a POST when the user answers is empty" in {
        val application = applicationBuilder(userAnswers = Option(emptyUserAnswers)).build()

        running(application) {
          val request = FakeRequest(POST, controllers.addFinancialInstitution.routes.CheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual controllers.routes.PageUnavailableController.onPageLoad.url
        }
      }
    }
  }

}
