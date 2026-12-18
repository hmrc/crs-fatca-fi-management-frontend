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
import models.{IndexViewModel, UserAnswers}
import play.api.Logging
import play.api.i18n.I18nSupport
import play.api.mvc.{Action, AnyContent, MessagesControllerComponents}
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
  view: IndexView,
  fileDetailsService: FileDetailsService
)(implicit ec: ExecutionContext, conf: FrontendAppConfig)
    extends FrontendBaseController
    with Logging
    with I18nSupport {

  def onPageLoad(goToYourFIs: Boolean = false): Action[AnyContent] = identify.async {
    implicit request =>
      val fatcaId = request.fatcaId
      ensureSession(request.userId).flatMap {
        _ =>
          subscriptionService.getSubscription(fatcaId).flatMap {
            sub =>
              if (sub.isBusiness && sub.businessName.isEmpty) {
                logger.error(s"Business Name is missing from Subscription with userId: [$fatcaId]")
                Future.successful(Redirect(controllers.routes.JourneyRecoveryController.onPageLoad()))
              } else {
                financialInstitutionsService
                  .getListOfFinancialInstitutions(fatcaId)
                  .map(_.nonEmpty)
                  .flatMap {
                    hasFis =>
                      fileDetailsService.checkSubscriptionHasRecentSubmissions(fatcaId).flatMap {
                        hasRecentSubmissions =>
                          val changeContactDetailsUrl = if (sub.isBusiness) conf.changeOrganisationDetailsUrl else conf.changeIndividualDetailsUrl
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

  private def ensureSession(userId: String): Future[Unit] =
    sessionRepository.get(userId).flatMap {
      case Some(_) => Future.successful(())
      case None =>
        sessionRepository
          .set(UserAnswers(userId))
          .map(
            _ => ()
          )
    }

}
