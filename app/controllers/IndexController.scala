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

package controllers

import config.FrontendAppConfig
import controllers.actions.IdentifierAction
import models.subscription.response.UserSubscription
import models.{IndexViewModel, UserAnswers}
import pages.PrivateBetaAccessCodePage
import play.api.Logging
import play.api.i18n.I18nSupport
import play.api.mvc.{Action, AnyContent, MessagesControllerComponents, Result}
import repositories.SessionRepository
import services.{FileDetailsService, FinancialInstitutionsService, SubscriptionService}
import uk.gov.hmrc.play.bootstrap.frontend.controller.FrontendBaseController
import views.html.IndexView

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class IndexController @Inject() (
  val controllerComponents: MessagesControllerComponents,
  sessionRepository: SessionRepository,
  identify: IdentifierAction,
  subscriptionService: SubscriptionService,
  financialInstitutionsService: FinancialInstitutionsService,
  frontendAppConfig: FrontendAppConfig,
  view: IndexView,
  fileDetailsService: FileDetailsService
)(implicit ec: ExecutionContext)
    extends FrontendBaseController
    with Logging
    with I18nSupport {

  def onPageLoad(goToYourFIs: Boolean = false): Action[AnyContent] = identify.async {
    implicit request =>
      val fatcaId = request.fatcaId
      ensureSession(request.userId).flatMap {
        userAnswers =>
          subscriptionService.getSubscription(fatcaId).flatMap {
            sub =>
              subscriptionRedirect(sub, userAnswers) match {
                case Some(result) => Future.successful(result)
                case None =>
                  financialInstitutionsService
                    .getListOfFinancialInstitutions(fatcaId)
                    .map(_.nonEmpty)
                    .flatMap {
                      hasFis =>
                        fileDetailsService.checkSubscriptionHasRecentSubmissions(fatcaId).flatMap {
                          hasRecentSubmissions =>
                            val contactDetailsUrl =
                              if (sub.isBusiness) frontendAppConfig.changeOrganisationDetailsUrl else frontendAppConfig.changeIndividualDetailsUrl

                            val changeContactDetailsUrl =
                              if (frontendAppConfig.privateBetaEnabled) {
                                userAnswers.get(PrivateBetaAccessCodePage) match {
                                  case Some(password) => s"$contactDetailsUrl?password=$password"
                                  case None           => contactDetailsUrl
                                }
                              } else {
                                contactDetailsUrl
                              }

                            val indexPageDetails =
                              IndexViewModel(sub.isBusiness, fatcaId, changeContactDetailsUrl, sub.businessName, hasFis, hasRecentSubmissions)

                            sessionRepository.get(fatcaId) flatMap {
                              case Some(_) =>
                                if (goToYourFIs) {
                                  Future.successful(Redirect(controllers.routes.YourFinancialInstitutionsController.onPageLoad()))
                                } else {
                                  Future.successful(Ok(view(indexPageDetails)))
                                }
                              case None =>
                                sessionRepository.set(UserAnswers(fatcaId)) map {
                                  case true =>
                                    if (goToYourFIs) {
                                      Redirect(controllers.routes.YourFinancialInstitutionsController.onPageLoad())
                                    } else {
                                      Ok(view(indexPageDetails))
                                    }
                                  case false =>
                                    logger.error(s"Failed to initialize user answers for userId: [$fatcaId]")
                                    Redirect(controllers.routes.JourneyRecoveryController.onPageLoad())
                                }
                            }
                        }
                    }
              }
          }
      }
  }

  private def subscriptionRedirect(sub: UserSubscription, userAnswers: UserAnswers): Option[Result] =
    if (isMigratedContact(sub)) {
      logger.warn(s"Migrated user - redirecting to capture updated contact information")
      Some(Redirect(redirectionUrl(userAnswers)))
    } else if (sub.isBusiness && sub.businessName.isEmpty) {
      logger.error("Business Name is missing from Subscription")
      Some(Redirect(controllers.routes.JourneyRecoveryController.onPageLoad()))
    } else {
      None
    }

  private def redirectionUrl(userAnswers: UserAnswers): String =
    if (frontendAppConfig.privateBetaEnabled) {
      userAnswers.get(PrivateBetaAccessCodePage) match {
        case Some(password) => s"${frontendAppConfig.provideContactUrl}?password=$password"
        case None           => frontendAppConfig.provideContactUrl
      }
    } else {
      frontendAppConfig.provideContactUrl
    }

  private def isMigratedContact(sub: UserSubscription): Boolean =
    sub.secondaryContact.exists(_.email.contains(frontendAppConfig.migrationIdentifier)) && sub.isBusiness

  private def ensureSession(userId: String): Future[UserAnswers] =
    sessionRepository.get(userId).flatMap {
      case Some(userAnswers) => Future.successful(userAnswers)
      case None =>
        val userAnswers = UserAnswers(userId)
        sessionRepository
          .set(userAnswers)
          .map(
            _ => userAnswers
          )
    }

}
