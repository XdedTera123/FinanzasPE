package pe.finanzaspe.app

import android.content.Context
import android.app.Activity
import pe.finanzaspe.app.data.local.database.FinanzasDatabase
import pe.finanzaspe.app.data.preferences.AppearancePreferences
import pe.finanzaspe.app.data.preferences.GmailPreferences
import pe.finanzaspe.app.data.preferences.PinPreferences
import pe.finanzaspe.app.domain.usecase.REPROCESSABLE_INBOX_FAILURES
import pe.finanzaspe.app.data.remote.gmail.GmailApiClient
import pe.finanzaspe.app.data.remote.gmail.GmailAuthorizationManager
import pe.finanzaspe.app.data.remote.gmail.GmailMessageMapper
import pe.finanzaspe.app.data.remote.gmail.GmailMimeDecoder
import pe.finanzaspe.app.data.remote.gmail.GmailRemoteDataSource
import pe.finanzaspe.app.data.repository.AccountRepositoryImpl
import pe.finanzaspe.app.data.repository.CategoryRepositoryImpl
import pe.finanzaspe.app.data.repository.GmailLocalRepositoryImpl
import pe.finanzaspe.app.data.repository.GmailRemoteRepositoryImpl
import pe.finanzaspe.app.data.repository.InMemoryGmailSyncSummaryRepository
import pe.finanzaspe.app.data.repository.MovementRepositoryImpl
import pe.finanzaspe.app.domain.repository.AccountRepository
import pe.finanzaspe.app.domain.repository.CategoryRepository
import pe.finanzaspe.app.domain.repository.GmailAuthorizationRepository
import pe.finanzaspe.app.domain.repository.GmailLocalRepository
import pe.finanzaspe.app.domain.repository.GmailRemoteRepository
import pe.finanzaspe.app.domain.repository.GmailSyncSummaryRepository
import pe.finanzaspe.app.domain.repository.MovementRepository
import pe.finanzaspe.app.domain.usecase.AddCategoryUseCase
import pe.finanzaspe.app.domain.usecase.AddMovementUseCase
import pe.finanzaspe.app.domain.usecase.DeleteCategoryUseCase
import pe.finanzaspe.app.domain.usecase.DeleteMovementUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountsUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetFilteredMovementsUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementByIdUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementsUseCase
import pe.finanzaspe.app.domain.usecase.UpdateCategoryUseCase
import pe.finanzaspe.app.domain.usecase.UpdateMovementUseCase
import pe.finanzaspe.app.domain.gmail.EmailParserEngine
import pe.finanzaspe.app.domain.usecase.AuthorizeGmailUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailConnectionStateUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailSyncSummaryUseCase
import pe.finanzaspe.app.domain.usecase.ParseGmailMessageUseCase
import pe.finanzaspe.app.domain.usecase.RevokeGmailAccessUseCase
import pe.finanzaspe.app.domain.usecase.SyncGmailUseCase

class AppContainer(context: Context, activityProvider: () -> Activity? = { null }) {
    private val database = FinanzasDatabase.getInstance(context)
    val reviewDao = database.reviewDao()
    val appearancePreferences = AppearancePreferences(context)

    val movementRepository: MovementRepository = MovementRepositoryImpl(database.movementDao())
    val categoryRepository: CategoryRepository = CategoryRepositoryImpl(database.categoryDao())
    val accountRepository: AccountRepository = AccountRepositoryImpl(database.accountDao())
    val gmailPreferences = GmailPreferences(context)
    val pinPreferences = PinPreferences(context)
    val gmailAuthorizationRepository: GmailAuthorizationRepository =
        GmailAuthorizationManager(context, activityProvider, gmailPreferences)
    val gmailRemoteRepository: GmailRemoteRepository = GmailRemoteRepositoryImpl(
        GmailRemoteDataSource(
            GmailApiClient(),
            GmailMessageMapper(GmailMimeDecoder()),
            isAlreadyRead = { id ->
                database.gmailDao().getProcessedMessage(id)?.let { it.failureReason !in REPROCESSABLE_INBOX_FAILURES } == true
            },
            startDate = gmailPreferences::startDate
        )
    )
    val gmailLocalRepository: GmailLocalRepository = GmailLocalRepositoryImpl(database.gmailDao())
    val gmailSyncSummaryRepository: GmailSyncSummaryRepository = InMemoryGmailSyncSummaryRepository()

    val addMovementUseCase = AddMovementUseCase(movementRepository)
    val updateMovementUseCase = UpdateMovementUseCase(movementRepository)
    val deleteMovementUseCase = DeleteMovementUseCase(movementRepository)
    val getMovementsUseCase = GetMovementsUseCase(movementRepository)
    val getFilteredMovementsUseCase = GetFilteredMovementsUseCase(movementRepository)
    val getMovementByIdUseCase = GetMovementByIdUseCase(movementRepository)
    val addCategoryUseCase = AddCategoryUseCase(categoryRepository)
    val getCategoriesUseCase = GetCategoriesUseCase(categoryRepository)
    val updateCategoryUseCase = UpdateCategoryUseCase(categoryRepository, movementRepository)
    val deleteCategoryUseCase = DeleteCategoryUseCase(categoryRepository)
    val getAccountsUseCase = GetAccountsUseCase(accountRepository)

    val authorizeGmailUseCase = AuthorizeGmailUseCase(gmailAuthorizationRepository)
    val revokeGmailAccessUseCase = RevokeGmailAccessUseCase(gmailAuthorizationRepository)
    val getGmailConnectionStateUseCase = GetGmailConnectionStateUseCase(gmailAuthorizationRepository)
    val parseGmailMessageUseCase = ParseGmailMessageUseCase(EmailParserEngine())
    val syncGmailUseCase = SyncGmailUseCase(
        gmailAuthorizationRepository,
        gmailRemoteRepository,
        gmailLocalRepository,
        parseGmailMessageUseCase,
        gmailSyncSummaryRepository
    )
    val getGmailSyncSummaryUseCase = GetGmailSyncSummaryUseCase(gmailSyncSummaryRepository)
}
