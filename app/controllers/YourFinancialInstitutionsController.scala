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
import controllers.actions.*
import forms.addFinancialInstitution.YourFinancialInstitutionsFormProvider
import pages.changeFinancialInstitution.ChangeFiDetailsInProgressId
import pages.{InstitutionDetail, PrivateBetaAccessCodePage, RemoveAreYouSurePage}
import play.api.i18n.{I18nSupport, MessagesApi}
import play.api.libs.json.Json
import play.api.mvc.{Action, AnyContent, MessagesControllerComponents}
import repositories.SessionRepository
import services.{FinancialInstitutionUpdateService, FinancialInstitutionsService}
import uk.gov.hmrc.play.bootstrap.frontend.controller.FrontendBaseController
import viewmodels.yourFinancialInstitutions.YourFinancialInstitutionsViewModel.getYourFinancialInstitutionsRows
import views.html.YourFinancialInstitutionsView

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class YourFinancialInstitutionsController @Inject() (
  override val messagesApi: MessagesApi,
  sessionRepository: SessionRepository,
  identify: IdentifierAction,
  getData: DataRetrievalAction,
  retrieveCtUTR: CtUtrRetrievalAction,
  requireData: DataRequiredAction,
  config: FrontendAppConfig,
  formProvider: YourFinancialInstitutionsFormProvider,
  val controllerComponents: MessagesControllerComponents,
  val financialInstitutionUpdateService: FinancialInstitutionUpdateService,
  val financialInstitutionsService: FinancialInstitutionsService,
  view: YourFinancialInstitutionsView
)(implicit ec: ExecutionContext)
    extends FrontendBaseController
    with I18nSupport {

  val form = formProvider()

  def onPageLoad(): Action[AnyContent] = (identify andThen retrieveCtUTR() andThen getData andThen requireData).async {
    implicit request =>
      val ua = request.userAnswers

      val removedInstitutionName: Option[String] = {
        val hasRemoved = ua.get(RemoveAreYouSurePage).fold[Option[Boolean]](None)(Some(_))
        hasRemoved match {
          case Some(true) =>
            ua
              .get(InstitutionDetail)
              .fold[Option[String]](None) {
                removedInstitution =>
                  Some(removedInstitution.FIName)
              }
          case _ => None
        }
      }
      for {
        institutions <- financialInstitutionsService.getListOfFinancialInstitutions(request.fatcaId)
        updatedInstitutions = institutions.map(
          i => i.copy(IsFIUser = i.IsFIUser && request.ctutr.isDefined)
        )
        answersWithoutRemoveFI <- Future.fromTry(request.userAnswers.remove(InstitutionDetail))
        answersWithoutChangeFI <- Future.fromTry(answersWithoutRemoveFI.remove(ChangeFiDetailsInProgressId))
        _                      <- sessionRepository.set(answersWithoutChangeFI)
      } yield Ok(view(form, getYourFinancialInstitutionsRows(updatedInstitutions, config.manageReport, config.reportingDisabled), removedInstitutionName))
  }

  def onSubmit(): Action[AnyContent] = (identify andThen getData andThen requireData).async {
    implicit request =>
      form
        .bindFromRequest()
        .fold(
          formWithErrors =>
            financialInstitutionsService.getListOfFinancialInstitutions(request.fatcaId) map {
              institutions => Ok(view(formWithErrors, getYourFinancialInstitutionsRows(institutions, config.manageReport, config.reportingDisabled)))
            },
          {
            case true =>
              val clearAnswers =
                if (config.privateBetaEnabled) {
                  request.userAnswers.get(PrivateBetaAccessCodePage) match {
                    case Some(password) =>
                      Future
                        .fromTry(
                          request.userAnswers.copy(data = Json.obj()).set(PrivateBetaAccessCodePage, password)
                        )
                        .flatMap(sessionRepository.set)

                    case None =>
                      financialInstitutionUpdateService.clearUserAnswers(request.userAnswers)
                  }
                } else {
                  financialInstitutionUpdateService.clearUserAnswers(request.userAnswers)
                }

              clearAnswers.map(
                _ => Redirect(controllers.addFinancialInstitution.routes.AddFIController.onPageLoad)
              )

            case false =>
              Future.successful(Redirect(controllers.routes.IndexController.onPageLoad()))
          }
        )
  }

}
