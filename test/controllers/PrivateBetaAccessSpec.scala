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

package controllers.actions

import base.SpecBase
import config.FrontendAppConfig
import controllers.routes
import models.UserAnswers
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.{verify, verifyNoInteractions, when}
import org.scalatestplus.mockito.MockitoSugar
import pages.PrivateBetaAccessCodePage
import play.api.mvc.Results.Ok
import play.api.test.Helpers._
import repositories.SessionRepository

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future

class PrivateBetaAccessSpec extends SpecBase with MockitoSugar {

  private val userId         = "test-user-id"
  private val privateBetaKey = s"fi-private-beta-$userId"
  private val password       = "password"

  private class Setup {

    val mockConfig            = mock[FrontendAppConfig]
    val mockSessionRepository = mock[SessionRepository]

    when(mockConfig.privateBetaEnabled).thenReturn(true)
    when(mockConfig.privateBetaPassword).thenReturn(password)

    val privateBetaAccess = new PrivateBetaAccess(mockConfig, mockSessionRepository)
  }

  "PrivateBetaAccess" - {

    "remember" - {

      "must save the configured private beta password against the user's private beta privateBetaKey" in new Setup {

        when(mockSessionRepository.set(any[UserAnswers]()))
          .thenReturn(Future.successful(true))

        privateBetaAccess.remember(userId).futureValue mustBe true

        val captor = ArgumentCaptor.forClass(classOf[UserAnswers])

        verify(mockSessionRepository).set(captor.capture())

        val savedAnswers = captor.getValue

        savedAnswers.id mustBe privateBetaKey
        savedAnswers.get(PrivateBetaAccessCodePage) mustBe Some(password)
      }

      "must return false when the repository fails to save the private beta password" in new Setup {

        when(mockSessionRepository.set(any[UserAnswers]()))
          .thenReturn(Future.successful(false))

        privateBetaAccess.remember(userId).futureValue mustBe false

        verify(mockSessionRepository).set(any[UserAnswers]())
      }
    }

    "clear" - {

      "must clear the user's private beta access" in new Setup {

        when(mockSessionRepository.clear(privateBetaKey))
          .thenReturn(Future.successful(true))

        privateBetaAccess.clear(userId).futureValue mustBe true

        verify(mockSessionRepository).clear(privateBetaKey)
      }

      "must return false when the repository fails to clear private beta access" in new Setup {

        when(mockSessionRepository.clear(privateBetaKey))
          .thenReturn(Future.successful(false))

        privateBetaAccess.clear(userId).futureValue mustBe false

        verify(mockSessionRepository).clear(privateBetaKey)
      }
    }

    "isAuthorisedPrivateBetaUser" - {

      "must return true without accessing the repository when private beta is disabled" in new Setup {

        when(mockConfig.privateBetaEnabled).thenReturn(false)

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe true

        verifyNoInteractions(mockSessionRepository)
      }

      "must return true when the stored password matches the configured password" in new Setup {

        val userAnswers = UserAnswers(privateBetaKey)
          .set(PrivateBetaAccessCodePage, password)
          .success
          .value

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(Some(userAnswers)))

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe true

        verify(mockSessionRepository).get(privateBetaKey)
      }

      "must return false when the stored password does not match the configured password" in new Setup {

        val userAnswers = UserAnswers(privateBetaKey)
          .set(PrivateBetaAccessCodePage, "incorrectPassword")
          .success
          .value

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(Some(userAnswers)))

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe false

        verify(mockSessionRepository).get(privateBetaKey)
      }

      "must return false when the configured password has changed" in new Setup {

        val userAnswers = UserAnswers(privateBetaKey)
          .set(PrivateBetaAccessCodePage, password)
          .success
          .value

        when(mockConfig.privateBetaPassword).thenReturn("newPassword")

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(Some(userAnswers)))

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe false

        verify(mockSessionRepository).get(privateBetaKey)
      }

      "must return false when user answers exist without a private beta password" in new Setup {

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(Some(UserAnswers(privateBetaKey))))

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe false

        verify(mockSessionRepository).get(privateBetaKey)
      }

      "must return false when no user answers exist" in new Setup {

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(None))

        privateBetaAccess.isAuthorisedPrivateBetaUser(userId).futureValue mustBe false

        verify(mockSessionRepository).get(privateBetaKey)
      }
    }

    "check" - {

      "must execute the supplied block when private beta is disabled" in new Setup {

        when(mockConfig.privateBetaEnabled).thenReturn(false)

        val result = privateBetaAccess.check(userId) {
          Future.successful(Ok)
        }

        status(result) mustBe OK

        verifyNoInteractions(mockSessionRepository)
      }

      "must execute the supplied block when the user has private beta access" in new Setup {

        val userAnswers = UserAnswers(privateBetaKey)
          .set(PrivateBetaAccessCodePage, password)
          .success
          .value

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(Some(userAnswers)))

        val result = privateBetaAccess.check(userId) {
          Future.successful(Ok)
        }

        status(result) mustBe OK
      }

      "must redirect to the service unavailable page when the user does not have private beta access" in new Setup {

        when(mockSessionRepository.get(privateBetaKey))
          .thenReturn(Future.successful(None))

        val result = privateBetaAccess.check(userId) {
          fail("The supplied block should not be executed")
        }

        status(result) mustBe SEE_OTHER
        redirectLocation(result).value mustBe routes.PrivateBetaController.unavailable().url
      }
    }
  }

}
