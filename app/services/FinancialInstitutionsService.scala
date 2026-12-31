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

import connectors.FinancialInstitutionsConnector
import models.FinancialInstitutions.TINType.{CRN, TURN, UTR}
import models.FinancialInstitutions.*
import models.email.ContactEmailInfo
import models.subscription.request.{ContactInformation, IndividualDetails, OrganisationDetails}
import models.{AddressIncAllFields, UserAnswers}
import pages.addFinancialInstitution.IsRegisteredBusiness.{FetchedRegisteredAddressPage, ReportForRegisteredBusinessPage}
import pages.addFinancialInstitution.*
import pages.changeFinancialInstitution.ChangeFiDetailsInProgressId
import pages.{CompanyRegistrationNumberPage, TrustURNPage}
import play.api.Logging
import uk.gov.hmrc.http.HeaderCarrier

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

class FinancialInstitutionsService @Inject() (
  connector: FinancialInstitutionsConnector,
  subscriptionService: SubscriptionService,
  emailService: EmailService
) extends Logging {

  def getListOfFinancialInstitutions(subscriptionId: String)(implicit
    hc: HeaderCarrier,
    ec: ExecutionContext
  ): Future[Seq[FIDetail]] = connector.viewFis(subscriptionId)

  def getFinancialInstitution(subscriptionId: String, fiId: String)(implicit
    hc: HeaderCarrier,
    ec: ExecutionContext
  ): Future[Option[FIDetail]] = connector.viewFi(subscriptionId, fiId)

  def getInstitutionById(details: Seq[FIDetail], fiid: String): Option[FIDetail] =
    details
      .find(
        detail => detail.FIID == fiid
      )
      .fold[Option[FIDetail]](None)(Some(_))

  def updateFinancialInstitution(subscriptionId: String, userAnswers: UserAnswers)(implicit
    hc: HeaderCarrier,
    ec: ExecutionContext
  ): Future[Unit] = connector.updateFI(buildUpdateFiDetailsRequest(subscriptionId, userAnswers))

  def addFinancialInstitution(subscriptionId: String, userAnswers: UserAnswers)(implicit
    hc: HeaderCarrier,
    ec: ExecutionContext
  ): Future[AddedFinancialInstitution] = {
    val request = buildCreateFiDetailsRequest(subscriptionId, userAnswers)

    for {
      response           <- connector.addFI(request)
      confirmationEmails <- sendConfirmationEmails(request, response.fiid)
    } yield AddedFinancialInstitution(response.fiid, confirmationEmails)
  }

  private def sendConfirmationEmails(
    request: CreateFIDetails,
    fiId: String
  )(implicit hc: HeaderCarrier, ec: ExecutionContext): Future[List[String]] =
    subscriptionService
      .getSubscription(request.SubscriptionID)
      .flatMap {
        subscription =>
          val userContacts = (subscription.primaryContact :: subscription.secondaryContact.toList)
            .map(toContactEmailInfo)

          val fiContacts =
            if (request.IsFIUser) {
              List.empty[ContactEmailInfo]
            } else {
              List(request.PrimaryContactDetails, request.SecondaryContactDetails).flatten.map {
                contact =>
                  ContactEmailInfo(contact.ContactName, contact.EmailAddress)
              }
            }

          val businessName = subscription.businessName.getOrElse(
            toContactEmailInfo(subscription.primaryContact).name
          )

          emailService.sendAddFiEmails(
            userContacts,
            fiContacts,
            businessName,
            request.FIName,
            fiId
          )
      }
      .recover {
        case NonFatal(_) =>
          logger.warn("FinancialInstitutionsService: Failed to send confirmation emails after adding financial institution")
          List.empty[String]
      }

  private def toContactEmailInfo(contact: ContactInformation): ContactEmailInfo = {
    val contactName = contact.contactInformation match {
      case OrganisationDetails(name)              => name
      case IndividualDetails(firstName, lastName) => s"$firstName $lastName"
    }

    ContactEmailInfo(contactName, contact.email)
  }

  def removeFinancialInstitution(details: FIDetail)(implicit
    hc: HeaderCarrier,
    ec: ExecutionContext
  ): Future[Unit] = {
    val removeFIDetail =
      RemoveFIDetail(details.SubscriptionID, details.FIID)
    connector.removeFi(removeFIDetail).map(_.body)
  }

  private def buildCreateFiDetailsRequest(subscriptionId: String, userAnswers: UserAnswers): CreateFIDetails =
    (for {
      fiName  <- userAnswers.get(NameOfFinancialInstitutionPage)
      address <- extractAddressIncAllFields(userAnswers)
    } yield CreateFIDetails(
      FIName = fiName,
      SubscriptionID = subscriptionId,
      TINDetails = extractAndSetTinDetails(userAnswers),
      GIIN = userAnswers.get(WhatIsGIINPage).map(_.value),
      IsFIUser = userAnswers.get(ReportForRegisteredBusinessPage).contains(true),
      AddressDetails = address,
      // TODO DAC6-4685: Exclude contact details from the CADX request when the FI is the registered business
      PrimaryContactDetails = extractPrimaryContactDetails(userAnswers),
      SecondaryContactDetails = extractSecondaryContactDetails(userAnswers)
    )).getOrElse(throw new IllegalStateException("Unable to build FIDetail"))

  private def buildUpdateFiDetailsRequest(subscriptionId: String, userAnswers: UserAnswers): AmendFIDetail =
    (for {
      fiid    <- userAnswers.get(ChangeFiDetailsInProgressId)
      fiName  <- userAnswers.get(NameOfFinancialInstitutionPage)
      address <- extractAddressIncAllFields(userAnswers)
    } yield AmendFIDetail(
      FIID = fiid,
      FIName = fiName,
      SubscriptionID = subscriptionId,
      TINDetails = Some(extractAndSetTinDetails(userAnswers)),
      GIIN = userAnswers.get(WhatIsGIINPage).map(_.value),
      IsFIUser = userAnswers.get(ReportForRegisteredBusinessPage).contains(true),
      AddressDetails = address,
      PrimaryContactDetails = extractPrimaryContactDetails(userAnswers),
      SecondaryContactDetails = extractSecondaryContactDetails(userAnswers)
    )).getOrElse(throw new IllegalStateException("Unable to build FIDetail"))

  private def extractAndSetTinDetails(userAnswers: UserAnswers): Seq[TINDetails] =
    userAnswers.get(HaveIdentificationNumbersPage) match {
      case Some(true) =>
        Seq(
          userAnswers
            .get(WhatIsUniqueTaxpayerReferencePage)
            .map(
              utr => TINDetails(UTR, utr.value, "GB")
            ),
          userAnswers
            .get(CompanyRegistrationNumberPage)
            .map(
              crn => TINDetails(CRN, crn.value, "GB")
            ),
          userAnswers
            .get(TrustURNPage)
            .map(
              trn => TINDetails(TURN, trn.value, "GB")
            )
        ).flatten

      case _ =>
        Seq(TINDetails.noTinAvailable)
    }

  private def extractPrimaryContactDetails(userAnswers: UserAnswers): Option[ContactDetails] = for {
    contactName  <- userAnswers.get(FirstContactNamePage)
    contactEmail <- userAnswers.get(FirstContactEmailPage)
  } yield ContactDetails(
    ContactName = contactName,
    EmailAddress = contactEmail,
    PhoneNumber = userAnswers.get(FirstContactPhoneNumberPage)
  )

  private def extractSecondaryContactDetails(userAnswers: UserAnswers): Option[ContactDetails] = for {
    contactName  <- userAnswers.get(SecondContactNamePage)
    contactEmail <- userAnswers.get(SecondContactEmailPage)
  } yield ContactDetails(
    ContactName = contactName,
    EmailAddress = contactEmail,
    PhoneNumber = userAnswers.get(SecondContactPhoneNumberPage)
  )

  private def extractAddressIncAllFields(userAnswers: UserAnswers): Option[AddressIncAllFields] =
    userAnswers
      .get(UkAddressPage)
      .map(_.toAddressIncAllFields)
      .orElse(
        userAnswers
          .get(SelectedAddressLookupPage)
          .map(_.toAddressIncAllFields)
      )
      .orElse(
        userAnswers
          .get(FetchedRegisteredAddressPage)
          .map(_.toAddressIncAllFields)
      )

}

case class AddedFinancialInstitution(fiid: String, confirmationEmails: List[String])
