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

import connectors.EmailConnector
import models.email.{ContactEmailInfo, EmailSent}
import play.api.Logging
import uk.gov.hmrc.http.HeaderCarrier

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class EmailService @Inject() (
  emailConnector: EmailConnector
)(implicit ec: ExecutionContext)
    extends Logging {

  final private val addFiTemplateId     = "crs_fatca_add_fi"
  final private val addFiUserTemplateId = "crs_fatca_add_fi_user"

  def sendAddFiEmails(
    userContacts: List[ContactEmailInfo],
    fiContacts: List[ContactEmailInfo],
    businessName: String,
    fiName: String,
    fiId: String
  )(implicit hc: HeaderCarrier): Future[List[String]] = {

    val userEmails = sendEmails(
      userContacts,
      addFiUserTemplateId,
      contact =>
        Map(
          "contactName"      -> contact.name,
          "businessName"     -> businessName,
          "reportingName"    -> fiName,
          "reportingFIName"  -> fiName,
          "sendingCompanyIN" -> fiId
        )
    )

    val fiEmails = sendEmails(
      fiContacts,
      addFiTemplateId,
      contact =>
        Map(
          "contactName"   -> contact.name,
          "businessName"  -> businessName,
          "reportingName" -> fiName
        )
    )

    for {
      userEmailAddresses <- userEmails
      fiEmailAddresses   <- fiEmails
    } yield userEmailAddresses ++ fiEmailAddresses
  }

  private def sendEmails(
    contacts: List[ContactEmailInfo],
    templateId: String,
    templateParams: ContactEmailInfo => Map[String, String]
  )(implicit hc: HeaderCarrier): Future[List[String]] =
    Future
      .traverse(contacts) {
        contact =>
          emailConnector.sendEmail(contact.email, templateId, templateParams(contact)).map {
            case EmailSent => Some(contact.email)
            case _ =>
              logger.warn(s"EmailService: Failed to send confirmation email using template $templateId")
              None
          }
      }
      .map(_.flatten)

}
