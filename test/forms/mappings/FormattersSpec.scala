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

package forms.mappings

import base.SpecBase
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.must.Matchers
import play.api.data.FormError

class FormattersSpec extends SpecBase with Formatters {

  "intFormatter" - {
    "should return the whole number error for a decimal value" in {
      val formatter = intFormatter(
        requiredKey = "error.required",
        wholeNumberKey = "error.wholeNumber",
        nonNumericKey = "error.nonNumeric",
        args = Seq("amount")
      )

      formatter.bind("amount", Map("amount" -> "12.5")) mustBe
        Left(Seq(FormError("amount", "error.wholeNumber", Seq("amount"))))
    }
  }

  "stringTrimFormatter" - {
    "should include the message param when the field is missing" in {
      stringTrimFormatter("error.required", "field name").bind("field", Map.empty) mustBe
        Left(Seq(FormError("field", "error.required", Seq("field name"))))
    }

    "should include the message param when the field is blank" in {
      stringTrimFormatter("error.required", "field name").bind("field", Map("field" -> "  ")) mustBe
        Left(Seq(FormError("field", "error.required", Seq("field name"))))
    }
  }

  "validatedTextFormatter" - {
    "should include the message param when the field is missing" in {
      validatedTextFormatter(
        requiredKey = "error.required",
        invalidKey = "error.invalid",
        lengthKey = "error.length",
        regex = "^[0-9]+$",
        maxLength = 5,
        msgArg = "field name"
      ).bind("field", Map.empty) mustBe
        Left(Seq(FormError("field", "error.required", Seq("field name"))))
    }
  }

  "validatedIdFormatter" - {
    "should include the message param for a missing value" in {
      validatedIdFormatter(
        requiredKey = "error.required",
        invalidKey = "error.invalid",
        invalidFormatKey = "error.format",
        regex = "^[0-9]+$",
        msgArg = "field name",
        acceptedLengths = Seq(3)
      ).bind("field", Map.empty) mustBe
        Left(Seq(FormError("field", "error.required", Seq("field name"))))
    }

    "should include the message param for an invalid value" in {
      validatedIdFormatter(
        requiredKey = "error.required",
        invalidKey = "error.invalid",
        invalidFormatKey = "error.format",
        regex = "^[0-9]+$",
        msgArg = "field name",
        acceptedLengths = Seq(3)
      ).bind("field", Map("field" -> "a12")) mustBe
        Left(Seq(FormError("field", "error.invalid", Seq("field name"))))
    }

    "should include the message param for an invalid length" in {
      validatedIdFormatter(
        requiredKey = "error.required",
        invalidKey = "error.invalid",
        invalidFormatKey = "error.format",
        regex = "^[0-9]+$",
        msgArg = "field name",
        acceptedLengths = Seq(3)
      ).bind("field", Map("field" -> "12")) mustBe
        Left(Seq(FormError("field", "error.format", Seq("field name"))))
    }
  }

  "validatedUrnFormatter" - {
    "should include the message param for a missing value" in {
      validatedUrnFormatter("error.required", "error.invalid", "error.format", "field name").bind("field", Map.empty) mustBe
        Left(Seq(FormError("field", "error.required", Seq("field name"))))
    }

    "should include the message param for invalid characters" in {
      validatedUrnFormatter("error.required", "error.invalid", "error.format", "field name")
        .bind("field", Map("field" -> "ABCDEFG-12345678")) mustBe
        Left(Seq(FormError("field", "error.invalid", Seq("field name"))))
    }

    "should include the message param for an invalid format" in {
      validatedUrnFormatter("error.required", "error.invalid", "error.format", "field name")
        .bind("field", Map("field" -> "ABC123")) mustBe
        Left(Seq(FormError("field", "error.format", Seq("field name"))))
    }
  }

}
