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

package models.FinancialInstitutions

import base.SpecBase
import models.AddressIncAllFields
import play.api.libs.json.{JsSuccess, Json}

class AmendFIDetailSpec extends SpecBase {

  "AmendFIDetail format" - {
    "must read and write a detail with all optional fields populated" in {
      val json = Json.toJson(testAmendFiDetail)

      AmendFIDetail.format.reads(json) mustBe JsSuccess(testAmendFiDetail)
    }

    "must read absent optional fields as None" in {
      val json = Json.obj(
        "FIID"           -> "683373339",
        "FIName"         -> "First FI",
        "SubscriptionID" -> "subscription-id",
        "IsFIUser"       -> true,
        "AddressDetails" -> Json.obj("AddressLine1" -> "2 High Street")
      )

      AmendFIDetail.format.reads(json) mustBe JsSuccess(
        AmendFIDetail(
          FIID = "683373339",
          FIName = "First FI",
          SubscriptionID = "subscription-id",
          TINDetails = None,
          GIIN = None,
          IsFIUser = true,
          AddressDetails = AddressIncAllFields(
            AddressLine1 = "2 High Street",
            AddressLine2 = None,
            AddressLine3 = None,
            AddressLine4 = None,
            PostalCode = None,
            CountryCode = None,
            Uprn = None
          ),
          PrimaryContactDetails = None,
          SecondaryContactDetails = None
        )
      )
    }
  }

}
