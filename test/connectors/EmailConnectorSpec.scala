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

package connectors

import base.SpecBase
import com.github.tomakehurst.wiremock.client.WireMock.{aResponse, equalToJson, post, postRequestedFor, urlEqualTo}
import com.github.tomakehurst.wiremock.http.Fault
import helpers.WireMockServerHandler
import models.email.{EmailNotSent, EmailSent}
import play.api.Application
import play.api.http.Status.{ACCEPTED, BAD_REQUEST, INTERNAL_SERVER_ERROR, OK}
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json

import scala.concurrent.ExecutionContext.Implicits.global

class EmailConnectorSpec extends SpecBase with WireMockServerHandler {

  lazy val app: Application = new GuiceApplicationBuilder()
    .configure(
      "microservice.services.email.port"  -> server.port(),
      "microservice.services.email.force" -> false
    )
    .build()

  lazy val connector: EmailConnector = app.injector.instanceOf[EmailConnector]

  private val emailUrl     = "/hmrc/email"
  private val emailAddress = "test@example.com"
  private val templateId   = "crs_fatca_add_fi"

  private val templateParams = Map(
    "contactName"   -> "Ben White",
    "businessName"  -> "Test Business Ltd",
    "reportingName" -> "Test Financial Institution"
  )

  "EmailConnector" - {

    "sendEmail" - {

      "must return EmailSent when the email service returns ACCEPTED" in {
        stubPostResponse(emailUrl, ACCEPTED, "")

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailSent
      }

      "must send the correct request body to the email service" in {
        stubPostResponse(emailUrl, ACCEPTED, "")

        val expectedRequest = Json.obj(
          "to"         -> List(emailAddress),
          "templateId" -> templateId,
          "parameters" -> templateParams,
          "force"      -> false
        )

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailSent

        server.verify(
          1,
          postRequestedFor(urlEqualTo(emailUrl))
            .withRequestBody(equalToJson(Json.stringify(expectedRequest)))
        )
      }

      "must return EmailNotSent when the email service returns OK instead of ACCEPTED" in {
        stubPostResponse(emailUrl, OK, "")

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailNotSent
      }

      "must return EmailNotSent when the email service returns BAD_REQUEST" in {
        stubPostResponse(emailUrl, BAD_REQUEST, "")

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailNotSent
      }

      "must return EmailNotSent when the email service returns INTERNAL_SERVER_ERROR" in {
        stubPostResponse(emailUrl, INTERNAL_SERVER_ERROR, "")

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailNotSent
      }

      "must return EmailNotSent when the email service connection fails" in {
        server.stubFor(
          post(urlEqualTo(emailUrl))
            .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER))
        )

        val result = connector.sendEmail(emailAddress, templateId, templateParams)

        result.futureValue mustBe EmailNotSent
      }
    }
  }

}
