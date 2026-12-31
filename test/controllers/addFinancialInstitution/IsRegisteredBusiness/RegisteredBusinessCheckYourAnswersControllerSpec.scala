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

package controllers.addFinancialInstitution.IsRegisteredBusiness

import base.SpecBase
import controllers.routes
import generators.{ModelGenerators, UserAnswersGenerator}
import models.UserAnswers
import navigation.{FakeNavigator, Navigator}
import org.jsoup.Jsoup
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.{reset, times, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatestplus.mockito.MockitoSugar.mock
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks.forAll
import pages.addFinancialInstitution.IsRegisteredBusiness.{FetchedRegisteredAddressPage, ReportForRegisteredBusinessPage}
import pages.addFinancialInstitution.NameOfFinancialInstitutionPage
import pages.{ConfirmationEmailsPage, FiidPage}
import play.api.inject.bind
import play.api.mvc.Call
import play.api.test.FakeRequest
import play.api.test.Helpers._
import repositories.{ChangeUserAnswersRepository, SessionRepository}
import services.{AddedFinancialInstitution, FinancialInstitutionsService}
import uk.gov.hmrc.http.HeaderCarrier
import viewmodels.govuk.SummaryListFluency

import scala.concurrent.{ExecutionContext, Future}

class RegisteredBusinessCheckYourAnswersControllerSpec
    extends SpecBase
    with SummaryListFluency
    with ModelGenerators
    with UserAnswersGenerator
    with BeforeAndAfterEach {

  private val mockFinancialInstitutionsService = mock[FinancialInstitutionsService]
  private val mockChangeUserAnswersRepository  = mock[ChangeUserAnswersRepository]
  private val mockSessionRepository            = mock[SessionRepository]

  private val registeredBusinessAnswers = userAnswersForAddUserAsFI
    .withPage(ReportForRegisteredBusinessPage, true)
    .withPage(NameOfFinancialInstitutionPage, fiName)

  override def beforeEach(): Unit = {
    reset(mockFinancialInstitutionsService)
    reset(mockChangeUserAnswersRepository)
    reset(mockSessionRepository)
    super.beforeEach()
  }

  "RegisteredBusinessCheckYourAnswers Controller" - {

    "must return OK and the correct view for a GET" in {
      def onwardRoute: Call = Call("GET", "/foo")

      forAll(fiRegistered.arbitrary) {
        (userAnswers: UserAnswers) =>
          val application = applicationBuilder(userAnswers = Option(userAnswers))
            .overrides(
              bind[Navigator].toInstance(new FakeNavigator(onwardRoute))
            )
            .build()

          running(application) {
            val request =
              FakeRequest(GET, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.onPageLoad().url)

            val result = route(application, request).value

            status(result) mustEqual OK
            val summaryList = Jsoup.parse(contentAsString(result)).select(".govuk-summary-list__value")
            summaryList.get(0).text() must fullyMatch regex "^(?:Yes|No)$"
          }
      }
    }

    "must redirect to pageUnavailable page for a GET when the user answers data is empty" in {
      val application = applicationBuilder(userAnswers = Option(emptyUserAnswers)).build()

      running(application) {
        val request =
          FakeRequest(GET, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.onPageLoad().url)

        val result = route(application, request).value

        status(result) mustEqual SEE_OTHER
        redirectLocation(result).value mustEqual routes.PageUnavailableController.onPageLoad.url
      }
    }

    "redirect to Missing Information when missing some UserAnswers for individual with id" in {
      def onwardRoute: Call = Call("GET", "/foo")

      forAll(fiRegisteredMissingAnswers.arbitrary) {
        (userAnswers: UserAnswers) =>
          val application = applicationBuilder(userAnswers = Option(userAnswers))
            .overrides(
              bind[Navigator].toInstance(new FakeNavigator(onwardRoute))
            )
            .build()

          running(application) {
            val request =
              FakeRequest(GET, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.onPageLoad().url)

            val result = route(application, request).value

            status(result) mustEqual SEE_OTHER
            redirectLocation(result).value mustBe routes.SomeInformationMissingController.onPageLoad().url
          }
      }
    }

    "redirect to Missing Information when UserAnswers is having Non UK Address with IsThisAddressCorrect as True" in {
      def onwardRoute: Call = Call("GET", "/foo")

      val userAnswers = userAnswersForAddUserAsFI.withPage(FetchedRegisteredAddressPage, testNonUKAddressResponse)
      val application = applicationBuilder(userAnswers = Option(userAnswers))
        .overrides(
          bind[Navigator].toInstance(new FakeNavigator(onwardRoute))
        )
        .build()

      running(application) {
        val request =
          FakeRequest(GET, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.onPageLoad().url)

        val result = route(application, request).value

        status(result) mustEqual SEE_OTHER
        redirectLocation(result).value mustBe routes.SomeInformationMissingController.onPageLoad().url
      }
    }

    "confirmAndAdd" - {

      "must save the FI ID and first user contact email address and redirect to the confirmation page" in {
        val confirmationEmails = List("firstuser@example.com")

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockFinancialInstitutionsService.addFinancialInstitution(any(), any())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(registeredBusinessAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockFinancialInstitutionsService),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository),
            bind[SessionRepository].toInstance(mockSessionRepository)
          )
          .build()

        running(application) {
          val request =
            FakeRequest(POST, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.confirmAndAdd().url)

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

      "must save the FI ID and both user contact email addresses in the correct order when the FI is the registered business" in {
        val confirmationEmails = List(
          "firstuser@example.com",
          "seconduser@example.com"
        )

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockFinancialInstitutionsService.addFinancialInstitution(any(), any())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(registeredBusinessAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockFinancialInstitutionsService),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository),
            bind[SessionRepository].toInstance(mockSessionRepository)
          )
          .build()

        running(application) {
          val request =
            FakeRequest(POST, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual controllers.addFinancialInstitution.routes.FinancialInstitutionAddedConfirmationController.onPageLoad.url

          val answersCaptor = ArgumentCaptor.forClass(classOf[UserAnswers])

          verify(mockSessionRepository, times(1)).set(answersCaptor.capture())
          verify(mockChangeUserAnswersRepository, times(1)).clear(any())

          val savedAnswers = answersCaptor.getValue

          savedAnswers.get(FiidPage) mustBe Some(testFiid)
          savedAnswers.get(ConfirmationEmailsPage) mustBe Some(confirmationEmails)
          savedAnswers.get(ReportForRegisteredBusinessPage) mustBe Some(true)
        }
      }

      "must save the FI ID and an empty email list when no confirmation emails were issued" in {
        val confirmationEmails = List.empty[String]

        when(mockChangeUserAnswersRepository.clear(any())).thenReturn(Future.successful(true))
        when(mockSessionRepository.set(any[UserAnswers]())).thenReturn(Future.successful(true))

        when(mockFinancialInstitutionsService.addFinancialInstitution(any(), any())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.successful(AddedFinancialInstitution(testFiid, confirmationEmails)))

        val application = applicationBuilder(userAnswers = Some(registeredBusinessAnswers))
          .overrides(
            bind[FinancialInstitutionsService].toInstance(mockFinancialInstitutionsService),
            bind[ChangeUserAnswersRepository].toInstance(mockChangeUserAnswersRepository),
            bind[SessionRepository].toInstance(mockSessionRepository)
          )
          .build()

        running(application) {
          val request =
            FakeRequest(POST, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.confirmAndAdd().url)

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

      "must redirect to pageUnavailable page for a POST when the user answers data is empty" in {
        val application = applicationBuilder(userAnswers = Option(emptyUserAnswers)).build()

        running(application) {
          val request =
            FakeRequest(POST, controllers.addFinancialInstitution.registeredBusiness.routes.RegisteredBusinessCheckYourAnswersController.confirmAndAdd().url)

          val result = route(application, request).value

          status(result) mustEqual SEE_OTHER
          redirectLocation(result).value mustEqual routes.PageUnavailableController.onPageLoad.url
        }
      }
    }
  }

}
