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

package models.readFIs.response

import base.SpecBase
import models.RequestType
import play.api.libs.json.{JsSuccess, Json}

class ViewFIDetailsSpec extends SpecBase {

  "ViewFIDetails format" - {
    "must read and write ViewFIDetails" in {
      val viewFIDetails = ViewFIDetails(
        ResponseCommon(
          OriginatingSystem = "CADX",
          TransmittingSystem = "EIS",
          RequestType = RequestType.VIEW,
          Regime = "CRFA",
          ResponseParameters = None
        ),
        ResponseDetails(Seq(testFiDetail))
      )

      ViewFIDetails.format.reads(Json.toJson(viewFIDetails)) mustBe JsSuccess(viewFIDetails)
    }

    "must read ViewFIDetails from json body" in {
      val json = (Json.parse(testViewFIDetailsBody) \ "ViewFIDetails").get
      val expected = ViewFIDetails(
        ResponseCommon(
          OriginatingSystem = "CADX",
          TransmittingSystem = "EIS",
          RequestType = RequestType.VIEW,
          Regime = "CRFA",
          ResponseParameters = None
        ),
        ResponseDetails(testFiDetails)
      )

      ViewFIDetails.format.reads(json) mustBe JsSuccess(expected)
    }
  }

}
