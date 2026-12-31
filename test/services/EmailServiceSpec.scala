/*
 * Copyright 2026 HM Revenue & Customs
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
import connectors.EmailConnector
import models.email.{ContactEmailInfo, EmailNotSent, EmailSent, EmailStatus}
import org.mockito.ArgumentMatchers.{any, eq => eqTo}
import org.mockito.Mockito.{never, reset, times, verify, when}
import org.scalatestplus.mockito.MockitoSugar._
import uk.gov.hmrc.http.HeaderCarrier
import org.scalatest.BeforeAndAfterEach
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.{ExecutionContext, Future}

class EmailServiceSpec extends SpecBase with BeforeAndAfterEach {

  private val mockEmailConnector: EmailConnector = mock[EmailConnector]
  private val service                            = new EmailService(mockEmailConnector)

  private val addFiTemplateId     = "crs_fatca_add_fi"
  private val addFiUserTemplateId = "crs_fatca_add_fi_user"

  private val firstUserContact  = ContactEmailInfo("Ben White", "ben@example.com")
  private val secondUserContact = ContactEmailInfo("John Smith", "john@example.com")
  private val firstFiContact    = ContactEmailInfo("Jane Brown", "jane@example.com")
  private val secondFiContact   = ContactEmailInfo("Ashley Green", "ashley@example.com")

  override def beforeEach(): Unit = {
    reset(mockEmailConnector)
    super.beforeEach()
  }

  private def userTemplateParams(contact: ContactEmailInfo): Map[String, String] =
    Map(
      "contactName"      -> contact.name,
      "businessName"     -> testBusinessName,
      "reportingName"    -> fiName,
      "reportingFIName"  -> fiName,
      "sendingCompanyIN" -> testFiid
    )

  private def fiTemplateParams(contact: ContactEmailInfo): Map[String, String] =
    Map(
      "contactName"   -> contact.name,
      "businessName"  -> testBusinessName,
      "reportingName" -> fiName
    )

  private def stubEmailResponse(
    contact: ContactEmailInfo,
    templateId: String,
    parameters: Map[String, String],
    status: EmailStatus
  ): Unit = {
    when(
      mockEmailConnector.sendEmail(
        eqTo(contact.email),
        eqTo(templateId),
        eqTo(parameters)
      )(any[HeaderCarrier](), any[ExecutionContext]())
    ).thenReturn(Future.successful(status))

    ()
  }

  private def verifyEmailSent(
    contact: ContactEmailInfo,
    templateId: String,
    parameters: Map[String, String]
  ): Unit = {
    verify(mockEmailConnector, times(1)).sendEmail(
      eqTo(contact.email),
      eqTo(templateId),
      eqTo(parameters)
    )(any[HeaderCarrier](), any[ExecutionContext]())

    ()
  }

  "EmailService" - {

    "sendAddFiEmails" - {

      "must send confirmation emails to the first user contact and first FI contact" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact),
            fiContacts = List(firstFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(firstUserContact.email, firstFiContact.email)

        verifyEmailSent(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact))
        verifyEmailSent(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact))

        verify(mockEmailConnector, times(2)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must send confirmation emails to both user contacts and both FI contacts in the correct order" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact), EmailSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailSent)
        stubEmailResponse(secondFiContact, addFiTemplateId, fiTemplateParams(secondFiContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact, secondUserContact),
            fiContacts = List(firstFiContact, secondFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(
          firstUserContact.email,
          secondUserContact.email,
          firstFiContact.email,
          secondFiContact.email
        )

        verifyEmailSent(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact))
        verifyEmailSent(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact))
        verifyEmailSent(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact))
        verifyEmailSent(secondFiContact, addFiTemplateId, fiTemplateParams(secondFiContact))

        verify(mockEmailConnector, times(4)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must send confirmation emails to both user contacts only when the FI is the registered business" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact, secondUserContact),
            fiContacts = Nil,
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(firstUserContact.email, secondUserContact.email)

        verifyEmailSent(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact))
        verifyEmailSent(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact))

        verify(mockEmailConnector, never()).sendEmail(
          any(),
          eqTo(addFiTemplateId),
          any()
        )(any[HeaderCarrier](), any[ExecutionContext]())

        verify(mockEmailConnector, times(2)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must send a confirmation email to the first user contact only when no other contacts are provided" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact),
            fiContacts = Nil,
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(firstUserContact.email)

        verifyEmailSent(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact))

        verify(mockEmailConnector, times(1)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must send confirmation emails to two user contacts and one FI contact" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact), EmailSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact, secondUserContact),
            fiContacts = List(firstFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(
          firstUserContact.email,
          secondUserContact.email,
          firstFiContact.email
        )

        verify(mockEmailConnector, times(3)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must send confirmation emails to one user contact and two FI contacts" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailSent)
        stubEmailResponse(secondFiContact, addFiTemplateId, fiTemplateParams(secondFiContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact),
            fiContacts = List(firstFiContact, secondFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(
          firstUserContact.email,
          firstFiContact.email,
          secondFiContact.email
        )

        verify(mockEmailConnector, times(3)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must return only successfully issued email addresses when one email fails" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailSent)
        stubEmailResponse(secondUserContact, addFiUserTemplateId, userTemplateParams(secondUserContact), EmailNotSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailSent)
        stubEmailResponse(secondFiContact, addFiTemplateId, fiTemplateParams(secondFiContact), EmailSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact, secondUserContact),
            fiContacts = List(firstFiContact, secondFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List(
          firstUserContact.email,
          firstFiContact.email,
          secondFiContact.email
        )

        verify(mockEmailConnector, times(4)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must return an empty list when all emails fail" in {
        stubEmailResponse(firstUserContact, addFiUserTemplateId, userTemplateParams(firstUserContact), EmailNotSent)
        stubEmailResponse(firstFiContact, addFiTemplateId, fiTemplateParams(firstFiContact), EmailNotSent)

        val result = service
          .sendAddFiEmails(
            userContacts = List(firstUserContact),
            fiContacts = List(firstFiContact),
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List.empty[String]

        verify(mockEmailConnector, times(2)).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }

      "must return an empty list without calling the connector when no contacts are provided" in {
        val result = service
          .sendAddFiEmails(
            userContacts = Nil,
            fiContacts = Nil,
            businessName = testBusinessName,
            fiName = fiName,
            fiId = testFiid
          )
          .futureValue

        result mustBe List.empty[String]

        verify(mockEmailConnector, never()).sendEmail(any(), any(), any())(any[HeaderCarrier](), any[ExecutionContext]())
      }
    }
  }

}
