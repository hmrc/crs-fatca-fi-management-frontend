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

package models

import base.SpecBase
import org.scalatest.matchers.must.Matchers
import pages.addFinancialInstitution.IsRegisteredBusiness.IsThisYourBusinessNamePage
import pages.addFinancialInstitution.NameOfFinancialInstitutionPage
import play.api.libs.json.{JsPath, JsResultException, Json}
import queries.Settable

class UserAnswersSpec extends SpecBase with Matchers {

  "UserAnswers get" - {
    "should return a value when the page exists" in {
      val userAnswers = emptyUserAnswers
        .withPage(NameOfFinancialInstitutionPage, "someFi")

      userAnswers.get(NameOfFinancialInstitutionPage) mustBe Some("someFi")
    }

    "should return None when the page does not exist" in {
      emptyUserAnswers.get(NameOfFinancialInstitutionPage) mustBe None
    }

    "should return None when the stored value is not of the expected type" in {
      val userAnswers = emptyUserAnswers.copy(
        data = Json.obj("nameOfFinancialInstitution" -> true)
      )

      userAnswers.get(NameOfFinancialInstitutionPage) mustBe None
    }
  }

  "UserAnswers set" - {
    "should set a value" in {
      val result = emptyUserAnswers
        .set(NameOfFinancialInstitutionPage, "test")
        .get

      result.data mustBe Json.obj("nameOfFinancialInstitution" -> "test")
    }

    "should return a failure when the value cannot be written at the page path" in {
      val nestedPage = new Settable[String] {
        override val path: JsPath = JsPath \ "scalar" \ "nested"
      }
      val userAnswers = emptyUserAnswers.copy(
        data = Json.obj("scalar" -> "not an object")
      )

      val result = userAnswers.set(nestedPage, "test")

      result.failed.get mustBe a[JsResultException]
    }

    "should cleanup by default" in {
      val usersAnswers = emptyUserAnswers
        .withPage(IsThisYourBusinessNamePage, true)
        .withPage(NameOfFinancialInstitutionPage, "test")
      val result = usersAnswers.set(IsThisYourBusinessNamePage, true).get
      result.data.value must not contain key(NameOfFinancialInstitutionPage.toString)
    }

    "should not cleanup when cleanup flag is false" in {
      val usersAnswers = emptyUserAnswers
        .withPage(IsThisYourBusinessNamePage, false)
        .withPage(NameOfFinancialInstitutionPage, "test")
      val result = usersAnswers.set(IsThisYourBusinessNamePage, false, cleanup = false).get
      result.data.value must contain key NameOfFinancialInstitutionPage.toString
    }
  }

  "UserAnswers remove" - {
    "should remove an existing value" in {
      val userAnswers = emptyUserAnswers
        .withPage(NameOfFinancialInstitutionPage, "test")

      val result = userAnswers.remove(NameOfFinancialInstitutionPage).get

      result.data mustBe Json.obj()
    }

    "should leave data unchanged when the page does not exist" in {
      val userAnswers = emptyUserAnswers
        .withPage(IsThisYourBusinessNamePage, false)

      val result = userAnswers.remove(NameOfFinancialInstitutionPage).get

      result.data mustBe userAnswers.data
    }
  }

}
