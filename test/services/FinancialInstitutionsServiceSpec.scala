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

package services

import base.SpecBase
import connectors.FinancialInstitutionsConnector
import generators.{ModelGenerators, UserAnswersGenerator}
import models.FinancialInstitutions.{FIDetail, SubmitFIDetailsResponse}
import models.UserAnswers
import models.email.ContactEmailInfo
import models.error.ApiError.UnexpectedResponse
import models.readFIs.response.ViewFIDetailsResponse
import models.subscription.request.{ContactInformation, IndividualDetails, OrganisationDetails}
import models.subscription.response.UserSubscription
import org.mockito.ArgumentMatchers.{any, eq => eqTo}
import org.mockito.Mockito.{never, reset, times, verify, when}
import org.scalatest.BeforeAndAfterEach
import org.scalatestplus.mockito.MockitoSugar._
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import pages.addFinancialInstitution.IsRegisteredBusiness.ReportForRegisteredBusinessPage
import pages.addFinancialInstitution.{
  FirstContactEmailPage,
  FirstContactNamePage,
  NameOfFinancialInstitutionPage,
  SecondContactEmailPage,
  SecondContactExistsPage,
  SecondContactNamePage
}
import pages.changeFinancialInstitution.ChangeFiDetailsInProgressId
import play.api.http.Status.OK
import play.api.libs.json._
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse}

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.{ExecutionContext, Future}

class FinancialInstitutionsServiceSpec extends SpecBase with ModelGenerators with UserAnswersGenerator with ScalaCheckPropertyChecks with BeforeAndAfterEach {

  val mockConnector: FinancialInstitutionsConnector = mock[FinancialInstitutionsConnector]
  val mockSubscriptionService: SubscriptionService  = mock[SubscriptionService]
  val mockEmailService: EmailService                = mock[EmailService]

  val sut = new FinancialInstitutionsService(
    mockConnector,
    mockSubscriptionService,
    mockEmailService
  )

  implicit override val hc: HeaderCarrier = HeaderCarrier()

  private val testSubscriptionId = "XE5123456789"

  private val firstUserContact  = ContactEmailInfo("Ben White", "ben@example.com")
  private val secondUserContact = ContactEmailInfo("John Smith", "john@example.com")
  private val firstFiContact    = ContactEmailInfo("Jane Brown", "jane@example.com")
  private val secondFiContact   = ContactEmailInfo("Ashley Green", "ashley@example.com")

  private val userSubscription = UserSubscription(
    crfaReference = testSubscriptionId,
    tradingName = Some(testBusinessName),
    gbUser = true,
    primaryContact = ContactInformation(
      OrganisationDetails(firstUserContact.name),
      firstUserContact.email,
      None
    ),
    secondaryContact = None
  )

  private val userSubscriptionWithSecondContact = userSubscription.copy(
    secondaryContact = Some(
      ContactInformation(
        OrganisationDetails(secondUserContact.name),
        secondUserContact.email,
        None
      )
    )
  )

  private val firstFiContactAnswers = userAnswersForAddFI
    .withPage(ReportForRegisteredBusinessPage, false)
    .withPage(NameOfFinancialInstitutionPage, fiName)
    .withPage(FirstContactNamePage, firstFiContact.name)
    .withPage(FirstContactEmailPage, firstFiContact.email)
    .withPage(SecondContactExistsPage, false)
    .removePage(SecondContactNamePage)
    .removePage(SecondContactEmailPage)

  private val bothFiContactAnswers = firstFiContactAnswers
    .withPage(SecondContactExistsPage, true)
    .withPage(SecondContactNamePage, secondFiContact.name)
    .withPage(SecondContactEmailPage, secondFiContact.email)

  private val registeredBusinessAnswers = userAnswersForAddUserAsFI
    .withPage(ReportForRegisteredBusinessPage, true)
    .withPage(NameOfFinancialInstitutionPage, fiName)

  override def beforeEach(): Unit = {
    reset(mockConnector)
    reset(mockSubscriptionService)
    reset(mockEmailService)
    super.beforeEach()
  }

  private def stubSuccessfulFiCreation(): Unit = {
    when(mockConnector.addFI(any())(any[HeaderCarrier](), any[ExecutionContext]()))
      .thenReturn(Future.successful(SubmitFIDetailsResponse(testFiid)))

    ()
  }

  private def stubSubscription(subscription: UserSubscription): Unit = {
    when(mockSubscriptionService.getSubscription(eqTo(testSubscriptionId))(any[HeaderCarrier](), any[ExecutionContext]()))
      .thenReturn(Future.successful(subscription))

    ()
  }

  private def stubEmailResponse(emails: List[String]): Unit = {
    when(mockEmailService.sendAddFiEmails(any(), any(), any(), any(), any())(any[HeaderCarrier]()))
      .thenReturn(Future.successful(emails))

    ()
  }

  "FinancialInstitutionsService" - {

    "getListOfFinancialInstitutions extracts list of FI details" in {
      val subscriptionId        = "XE5123456789"
      val viewFIDetailsResponse = Json.parse(testViewFIDetailsBody).as[ViewFIDetailsResponse]
      val mockResponse          = Future.successful(viewFIDetailsResponse.ViewFIDetails.ResponseDetails.FIDetails)

      when(mockConnector.viewFis(subscriptionId)).thenReturn(mockResponse)
      val result: Future[Seq[FIDetail]] = sut.getListOfFinancialInstitutions(subscriptionId)
      result.futureValue mustBe testFiDetails
    }

    "getListOfFinancialInstitutions return empty response when no matching records error is returned" in {
      val subscriptionId = "XE5123456789"
      val mockResponse   = Future.successful(Seq.empty)

      when(mockConnector.viewFis(subscriptionId)).thenReturn(mockResponse)
      val result: Future[Seq[FIDetail]] = sut.getListOfFinancialInstitutions(subscriptionId)
      result.futureValue mustBe Seq.empty
    }

    "getListOfFinancialInstitutions throws exception when unexpected error is returned" in {
      val subscriptionId = "XE5123456789"
      val mockResponse   = Future.failed(UnexpectedResponse)

      when(mockConnector.viewFis(subscriptionId)).thenReturn(mockResponse)
      val result: Future[Seq[FIDetail]] = sut.getListOfFinancialInstitutions(subscriptionId)
      an[Exception] must be thrownBy result.futureValue
    }

    "getFinancialInstitution" - {

      "must return financial institution details" in {
        val fiId                  = "some-fiid"
        val subscriptionId        = "XE5123456789"
        val viewFIDetailsResponse = Json.parse(testViewFIDetailsBody).as[ViewFIDetailsResponse]
        val mockResponse          = Future.successful(viewFIDetailsResponse.ViewFIDetails.ResponseDetails.FIDetails.headOption)

        when(mockConnector.viewFi(subscriptionId, fiId))
          .thenReturn(mockResponse)

        val result = sut.getFinancialInstitution(subscriptionId, fiId)

        result.futureValue.value mustBe testFiDetail
      }

      "must return None when there is no financial institution details" in {
        val fiId           = "some-fiid"
        val subscriptionId = "XE5123456789"
        val mockResponse   = Future.successful(None)

        when(mockConnector.viewFi(subscriptionId, fiId))
          .thenReturn(mockResponse)

        val result = sut.getFinancialInstitution(subscriptionId, fiId)

        result.futureValue mustBe None
      }

      "throws exception when unexpected error is returned" in {
        val fiId           = "some-fiid"
        val subscriptionId = "XE5123456789"
        val mockResponse   = Future.failed(UnexpectedResponse)

        when(mockConnector.viewFi(subscriptionId, fiId))
          .thenReturn(mockResponse)

        val result = sut.getFinancialInstitution(subscriptionId, fiId)
        an[Exception] must be thrownBy result.futureValue
      }
    }

    "getInstitutionById extracts details matching given FIID" in {
      val fiid      = "683373339"
      val noFiid    = "000000000"
      val fiDetails = testFiDetails

      sut.getInstitutionById(fiDetails, fiid) mustBe Some(testFiDetail)
      sut.getInstitutionById(fiDetails, noFiid) mustBe None
    }

    "addFinancialInstitution" - {

      "must successfully add FI details" in {
        stubSuccessfulFiCreation()
        stubSubscription(userSubscription)
        stubEmailResponse(List(firstUserContact.email))

        forAll(fiNotRegistered.arbitrary) {
          (userAnswers: UserAnswers) =>
            val result = sut.addFinancialInstitution(testSubscriptionId, userAnswers)

            result.futureValue mustBe AddedFinancialInstitution(
              testFiid,
              List(firstUserContact.email)
            )
        }
      }

      "must send confirmation emails to the first user contact and first FI contact" in {
        val expectedEmails = List(firstUserContact.email, firstFiContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(userSubscription)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockSubscriptionService, times(1)).getSubscription(
          eqTo(testSubscriptionId)
        )(any[HeaderCarrier](), any[ExecutionContext]())

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact)),
          eqTo(List(firstFiContact)),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must send confirmation emails to both user contacts and both FI contacts" in {
        val expectedEmails = List(
          firstUserContact.email,
          secondUserContact.email,
          firstFiContact.email,
          secondFiContact.email
        )

        stubSuccessfulFiCreation()
        stubSubscription(userSubscriptionWithSecondContact)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, bothFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact, secondUserContact)),
          eqTo(List(firstFiContact, secondFiContact)),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must send confirmation emails to both user contacts only when the FI is the registered business" in {
        val expectedEmails = List(firstUserContact.email, secondUserContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(userSubscriptionWithSecondContact)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, registeredBusinessAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact, secondUserContact)),
          eqTo(List.empty[ContactEmailInfo]),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must send a confirmation email to the first user contact only when the FI is the registered business with no second contact" in {
        val expectedEmails = List(firstUserContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(userSubscription)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, registeredBusinessAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact)),
          eqTo(List.empty[ContactEmailInfo]),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must exclude FI contacts when the FI is the registered business even if FI contact details exist in user answers" in {
        val answers = bothFiContactAnswers
          .withPage(ReportForRegisteredBusinessPage, true)

        val expectedEmails = List(firstUserContact.email, secondUserContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(userSubscriptionWithSecondContact)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, answers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact, secondUserContact)),
          eqTo(List.empty[ContactEmailInfo]),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must use the organisation contact name when trading name is missing" in {
        val subscriptionWithoutTradingName = userSubscription.copy(tradingName = None)
        val expectedEmails                 = List(firstUserContact.email, firstFiContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(subscriptionWithoutTradingName)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact)),
          eqTo(List(firstFiContact)),
          eqTo(firstUserContact.name),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must use the individual's full name when the subscription contains individual contact details" in {
        val individualSubscription = userSubscription.copy(
          tradingName = None,
          primaryContact = ContactInformation(
            IndividualDetails("Ben", "White"),
            firstUserContact.email,
            None
          )
        )

        val expectedEmails = List(firstUserContact.email, firstFiContact.email)

        stubSuccessfulFiCreation()
        stubSubscription(individualSubscription)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact)),
          eqTo(List(firstFiContact)),
          eqTo(firstUserContact.name),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must return only the email addresses successfully issued by the email service" in {
        val expectedEmails = List(
          firstUserContact.email,
          firstFiContact.email,
          secondFiContact.email
        )

        stubSuccessfulFiCreation()
        stubSubscription(userSubscriptionWithSecondContact)
        stubEmailResponse(expectedEmails)

        val result = sut.addFinancialInstitution(testSubscriptionId, bothFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, expectedEmails)

        verify(mockEmailService, times(1)).sendAddFiEmails(
          eqTo(List(firstUserContact, secondUserContact)),
          eqTo(List(firstFiContact, secondFiContact)),
          eqTo(testBusinessName),
          eqTo(fiName),
          eqTo(testFiid)
        )(any[HeaderCarrier]())
      }

      "must successfully add the FI and return an empty email list when the email service fails" in {
        stubSuccessfulFiCreation()
        stubSubscription(userSubscription)

        when(mockEmailService.sendAddFiEmails(any(), any(), any(), any(), any())(any[HeaderCarrier]()))
          .thenReturn(Future.failed(UnexpectedResponse))

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, List.empty[String])

        verify(mockEmailService, times(1)).sendAddFiEmails(
          any(),
          any(),
          any(),
          any(),
          any()
        )(any[HeaderCarrier]())
      }

      "must successfully add the FI and return an empty email list when subscription retrieval fails" in {
        stubSuccessfulFiCreation()

        when(mockSubscriptionService.getSubscription(any())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.failed(UnexpectedResponse))

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers).futureValue

        result mustBe AddedFinancialInstitution(testFiid, List.empty[String])

        verify(mockEmailService, never()).sendAddFiEmails(
          any(),
          any(),
          any(),
          any(),
          any()
        )(any[HeaderCarrier]())
      }

      "must not retrieve subscription details or send confirmation emails when FI creation fails" in {
        when(mockConnector.addFI(any())(any[HeaderCarrier](), any[ExecutionContext]()))
          .thenReturn(Future.failed(UnexpectedResponse))

        val result = sut.addFinancialInstitution(testSubscriptionId, firstFiContactAnswers)

        result.failed.futureValue mustBe UnexpectedResponse

        verify(mockSubscriptionService, never()).getSubscription(
          any()
        )(any[HeaderCarrier](), any[ExecutionContext]())

        verify(mockEmailService, never()).sendAddFiEmails(
          any(),
          any(),
          any(),
          any(),
          any()
        )(any[HeaderCarrier]())
      }
    }

    "updateFinancialInstitution updates FI details" in {
      val subscriptionId = "XE5123456789"

      val mockResponse = Future.successful(())

      forAll(fiRegistered.arbitrary) {
        (userAnswers: UserAnswers) =>
          val updatedAnswers = userAnswers.withPage(ChangeFiDetailsInProgressId, "123456789")
          when(mockConnector.updateFI(any())(any[HeaderCarrier](), any[ExecutionContext]())).thenReturn(mockResponse)
          val result = sut.updateFinancialInstitution(subscriptionId, updatedAnswers)
          result.futureValue mustBe ()
      }
    }

    "removeFinancialInstitution triggers removeFi" in {
      val mockResponse = Future.successful(HttpResponse(OK, "{}"))
      when(mockConnector.removeFi(any())(any[HeaderCarrier](), any[ExecutionContext]())).thenReturn(mockResponse)
      val result = sut.removeFinancialInstitution(testFiDetail)
      result.futureValue mustBe ()
    }

  }

}
