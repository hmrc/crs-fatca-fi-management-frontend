/*
 * Copyright 2023 HM Revenue & Customs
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

import config.FrontendAppConfig
import models.UniqueTaxpayerReference
import play.api.Logging
import play.api.libs.json.Json
import play.api.libs.ws.JsonBodyWritables.writeableOf_JsValue
import uk.gov.hmrc.http.*
import uk.gov.hmrc.http.HttpErrorFunctions.is2xx
import uk.gov.hmrc.http.HttpReads.Implicits.*
import uk.gov.hmrc.http.client.HttpClientV2

import java.net.URL
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class RegistrationWithUtrConnector @Inject() (val config: FrontendAppConfig, val http: HttpClientV2) extends Logging {

  def sendAndRetrieveRegWithUtr(
    uniqueTaxpayerReference: UniqueTaxpayerReference
  )(implicit hc: HeaderCarrier, ec: ExecutionContext): Future[HttpResponse] = {
    val endpoint = new URL(s"${config.registrationUrl}/crs-fatca-registration/registration/organisation/utr-only")

    http
      .post(url"$endpoint")
      .withBody(Json.toJson(uniqueTaxpayerReference))
      .execute[HttpResponse]
      .flatMap {
        case response if is2xx(response.status) =>
          Future.successful(response)
        case response =>
          Future.failed(new HttpException(s"Registration failed with status ${response.status}: ${response.body}", response.status))
      }
  }

}
