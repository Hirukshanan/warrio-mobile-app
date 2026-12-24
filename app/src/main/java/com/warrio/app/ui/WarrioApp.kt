package com.warrio.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.warrio.app.ui.auth.LoginRoute
import com.warrio.app.ui.auth.RegistrationRoute
import com.warrio.app.auth.AuthSession
import com.warrio.app.auth.stableFakeUserId
import com.warrio.app.data.DigitalWarrantyStatus
import com.warrio.app.data.FirebaseAccountDataRepository
import com.warrio.app.data.FirebaseRetailerRepository
import com.warrio.app.data.RetailerRepository
import com.warrio.app.data.productForDisplay
import com.warrio.app.ui.claim.ClaimSubmissionScreen
import com.warrio.app.ui.claim.WarrantyClaimUiModel
import com.warrio.app.ui.claim.addClaimToProduct
import org.json.JSONArray
import org.json.JSONObject
import com.warrio.app.ui.customer.CustomerTab
import com.warrio.app.ui.customer.DashboardScreen
import com.warrio.app.ui.customer.ProductWalletScreen
import com.warrio.app.ui.customer.ReceiptScanScreen
import com.warrio.app.ui.customer.ProductDetailsScreen
import com.warrio.app.ui.customer.WalletProductUiModel
import com.warrio.app.ui.document.DocumentAttachmentUiModel
import com.warrio.app.ui.document.DocumentUploadScreen
import com.warrio.app.ui.product.ManualProductRoute
import com.warrio.app.ui.product.ManualProductViewModel
import com.warrio.app.ui.retailer.RetailerDashboardScreen
import com.warrio.app.ui.retailer.RetailerViewModel
import com.warrio.app.ui.retailer.WarrantyQrScanScreen
import com.warrio.app.ui.retailer.WarrantyVerificationViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun WarrioApp(
    navController: NavHostController = rememberNavController(),
) {
    val appContext = LocalContext.current.applicationContext
    val firebaseApp = remember(appContext) { FirebaseApp.getApps(appContext).firstOrNull() }
    val firebaseAuth = remember(firebaseApp) { firebaseApp?.let { FirebaseAuth.getInstance(it) } }
    val cloudRepository = remember(firebaseApp) {
        firebaseApp?.let { app -> FirebaseAccountDataRepository(FirebaseFirestore.getInstance(app)) }
    }
    val coroutineScope = rememberCoroutineScope()
    var activeAccountId by remember(firebaseAuth) {
        mutableStateOf(firebaseAuth?.currentUser?.uid)
    }
    var accountDataLoaded by remember { mutableStateOf(false) }
    var accountLoadRequest by remember { mutableIntStateOf(0) }
    val retailer = remember(activeAccountId, accountLoadRequest, firebaseApp) {
        val uid = activeAccountId
        if (firebaseApp != null && firebaseAuth != null && uid != null) {
            FirebaseRetailerRepository(FirebaseFunctions.getInstance(firebaseApp), firebaseAuth, uid)
        } else null
    }
    val retailerAccess by key(retailer) {
        produceState(RetailerAccess.Checking) {
            retailerAccessStates(retailer, networkConnectivity(appContext)).collect { value = it }
        }
    }
    var notificationsAllowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val walletProducts = remember { mutableStateListOf<WalletProductUiModel>() }
    val customerSession: CustomerSessionViewModel = viewModel()
    customerSession.bindAccount(activeAccountId)
    val productDocuments = customerSession.productDocuments
    val productClaims = remember {
        mutableStateMapOf<String, List<WarrantyClaimUiModel>>()
    }
    var selectedProduct by customerSession.selectedProduct

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsAllowed = granted
        if (granted) walletProducts.forEach { WarrantyReminderScheduler.schedule(appContext, it) }
    }

    fun preferencesFor(accountId: String) = appContext.getSharedPreferences(
        accountPreferencesFileName(accountId),
        android.content.Context.MODE_PRIVATE,
    )

    fun migrateLegacyAccountData(email: String, firebaseUserId: String) {
        if (email.isBlank()) return
        val legacyPreferences = preferencesFor(stableFakeUserId(email))
        val firebasePreferences = preferencesFor(firebaseUserId)
        val legacyProducts = loadProducts(legacyPreferences)
        val legacyClaims = loadClaims(legacyPreferences).values.flatten()
        if (legacyProducts.isEmpty() && legacyClaims.isEmpty()) return

        val importedProducts = mergeAccountRecords(
            destinationRecords = loadProducts(firebasePreferences),
            importedRecords = legacyProducts,
        ) { it.id }
        val importedClaims = mergeAccountRecords(
            destinationRecords = loadClaims(firebasePreferences).values.flatten(),
            importedRecords = legacyClaims,
        ) { it.id }
        firebasePreferences.edit()
            .putString("products", importedProducts.toJson().toString())
            .putString("claims", importedClaims.toClaimsJson().toString())
            .apply()
        // Keep the prior account-scoped data as a recoverable copy after importing it.
    }

    LaunchedEffect(activeAccountId, accountLoadRequest) {
        val accountId = activeAccountId ?: return@LaunchedEffect
        val loadRequest = accountLoadRequest
        accountDataLoaded = false
        firebaseAuth?.currentUser
            ?.takeIf { it.uid == accountId }
            ?.email
            ?.let { email -> migrateLegacyAccountData(email, accountId) }
        val accountPreferences = preferencesFor(accountId)
        val restoredProducts = loadProducts(accountPreferences)
        walletProducts.clear()
        walletProducts.addAll(restoredProducts)
        restoredProducts.forEach { WarrantyReminderScheduler.schedule(appContext, it) }
        productClaims.clear()
        productClaims.putAll(loadClaims(accountPreferences))
        accountDataLoaded = true
        appContext.getSharedPreferences(
            REMINDER_ACCOUNT_PREFERENCES,
            android.content.Context.MODE_PRIVATE,
        ).edit().putString(ACTIVE_REMINDER_ACCOUNT_ID, accountId).apply()
        cloudRepository?.let { repository ->
            try {
                val snapshot = repository.synchronize(
                    accountId = accountId,
                    localProducts = walletProducts.toList(),
                    localClaims = productClaims.values.flatten(),
                )
                applyAccountSyncResultIfCurrent(
                    accountId = accountId,
                    loadRequest = loadRequest,
                    activeAccountId = activeAccountId,
                    activeLoadRequest = accountLoadRequest,
                    authenticatedAccountId = firebaseAuth?.currentUser?.uid,
                    snapshot = snapshot,
                    walletProducts = walletProducts,
                    productClaims = productClaims,
                    persist = { products, claims ->
                        accountPreferences.edit()
                            .putString("products", products.toJson().toString())
                            .putString("claims", claims.toClaimsJson().toString())
                            .apply()
                    },
                    scheduleReminder = { WarrantyReminderScheduler.schedule(appContext, it) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the device copy available when the network or Firebase is unavailable.
                if (activeAccountId == accountId && accountLoadRequest == loadRequest &&
                    firebaseAuth?.currentUser?.uid == accountId
                ) {
                    Toast.makeText(
                        appContext,
                        "Cloud sync failed. Your device copy is safe; try signing in again later.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    fun activateAccount(session: AuthSession) {
        migrateLegacyAccountData(session.email, session.userId)
        val reminderPreferences = appContext.getSharedPreferences(
            REMINDER_ACCOUNT_PREFERENCES,
            android.content.Context.MODE_PRIVATE,
        )
        val previousAccountId = reminderPreferences.getString(ACTIVE_REMINDER_ACCOUNT_ID, null)
        if (previousAccountId != null && previousAccountId != session.userId) {
            loadProducts(preferencesFor(previousAccountId)).forEach { product ->
                WarrantyReminderScheduler.cancel(appContext, product.id)
            }
        }
        reminderPreferences.edit().putString(ACTIVE_REMINDER_ACCOUNT_ID, session.userId).apply()
        accountDataLoaded = false
        accountLoadRequest += 1
        activeAccountId = session.userId
        customerSession.resetForAccount(session.userId)
        walletProducts.clear()
        productClaims.clear()
    }

    fun signOut() {
        val accountId = activeAccountId
        accountLoadRequest += 1
        if (accountId != null) {
            loadProducts(preferencesFor(accountId))
                .plus(walletProducts)
                .distinctBy { it.id }
                .forEach { WarrantyReminderScheduler.cancel(appContext, it.id) }
        }
        appContext.getSharedPreferences(
            REMINDER_ACCOUNT_PREFERENCES,
            android.content.Context.MODE_PRIVATE,
        ).edit().remove(ACTIVE_REMINDER_ACCOUNT_ID).apply()
        firebaseAuth?.signOut()
        activeAccountId = null
        accountDataLoaded = false
        customerSession.resetForAccount(null)
        walletProducts.clear()
        productClaims.clear()
        navController.openLogin()
    }

    if (shouldShowAccountRestoreLoading(activeAccountId, accountDataLoaded)) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    } else NavHost(
        navController = navController,
        startDestination = startDestinationForAccount(activeAccountId),
    ) {
        composable(WarrioDestination.Login.route) {
            LoginRoute(
                onAuthenticated = { session ->
                    activateAccount(session)
                    navController.openDashboard()
                },
                onOpenRegistration = {
                    navController.navigate(WarrioDestination.Register.route)
                },
            )
        }
        composable(WarrioDestination.Register.route) {
            RegistrationRoute(
                onAuthenticated = { session ->
                    activateAccount(session)
                    navController.openDashboard()
                },
                onOpenLogin = { navController.popBackStack() },
            )
        }
        composable(WarrioDestination.Dashboard.route) {
            DashboardScreen(
                products = walletProducts,
                notificationsAllowed = notificationsAllowed,
                onEnableNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notificationsAllowed = true
                        walletProducts.forEach { WarrantyReminderScheduler.schedule(appContext, it) }
                    }
                },
                onOpenWallet = {
                    navController.navigate(WarrioDestination.Wallet.route) {
                        launchSingleTop = true
                    }
                },
                onSignOut = ::signOut,
                onOpenRetailer = if (retailerAccess == RetailerAccess.Active) {
                    { navController.navigate(WarrioDestination.RetailerDashboard.route) { launchSingleTop = true } }
                } else null,
            )
        }
        composable(WarrioDestination.RetailerDashboard.route) {
            RetailerRoute(retailerAccess, retailer, onBack = { navController.popBackStack() }) { repository ->
                val model = viewModel<RetailerViewModel>(key = "retailer-$activeAccountId-$accountLoadRequest") {
                    RetailerViewModel(repository)
                }
                RetailerDashboardScreen(
                    model = model,
                    onBack = { navController.popBackStack() },
                    onScanWarranty = {
                        navController.navigate(WarrioDestination.WarrantyQrScan.route) { launchSingleTop = true }
                    },
                )
            }
        }
        composable(WarrioDestination.WarrantyQrScan.route) {
            RetailerRoute(retailerAccess, retailer, onBack = { navController.popBackStack() }) { repository ->
                val model = viewModel<WarrantyVerificationViewModel>(
                    key = "verification-$activeAccountId-$accountLoadRequest",
                ) { WarrantyVerificationViewModel(repository) }
                key(model) {
                    WarrantyQrScanScreen(model, onBack = { navController.popBackStack() })
                }
            }
        }
        composable(WarrioDestination.Wallet.route) {
            val accountId = activeAccountId
            val loadRequest = accountLoadRequest
            val productIds = walletProducts.map { it.id }
            val warrantyStatuses = key(accountId, loadRequest, productIds, cloudRepository) {
                val statuses by produceState<Map<String, DigitalWarrantyStatus>>(
                    productIds.associateWith { DigitalWarrantyStatus.Checking },
                ) {
                    val repository = cloudRepository
                    if (accountId == null || repository == null || firebaseAuth?.currentUser?.uid != accountId) {
                        value = productIds.associateWith { DigitalWarrantyStatus.Unavailable }
                    } else {
                        productIds.forEach { productId ->
                            launch {
                                val status = try {
                                    repository.readDigitalWarranty(accountId, productId)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    DigitalWarrantyStatus.Unavailable
                                }
                                if (activeAccountId == accountId && accountLoadRequest == loadRequest &&
                                    firebaseAuth.currentUser?.uid == accountId
                                ) {
                                    value = value + (productId to status)
                                }
                            }
                        }
                    }
                }
                statuses
            }
            ProductWalletScreen(
                onScanReceipt = {
                    navController.navigate(WarrioDestination.ReceiptScan.route) {
                        launchSingleTop = true
                    }
                },
                products = walletProducts,
                warrantyStatuses = warrantyStatuses,
                onSelectTab = { selectedTab ->
                    if (selectedTab == CustomerTab.DASHBOARD) {
                        navController.popBackStack(
                            route = WarrioDestination.Dashboard.route,
                            inclusive = false,
                        )
                    }
                },
                onAddProduct = {
                    navController.navigate(WarrioDestination.AddProduct.route)
                },
                onOpenProduct = { product ->
                    selectedProduct = product
                    navController.navigate(WarrioDestination.ProductDetails.route)
                },
            )
        }
        composable(WarrioDestination.AddProduct.route) {
            ManualProductRoute(
                onBack = { navController.popBackStack() },
                onProductCreated = { product ->
                    walletProducts.add(product)
                    WarrantyReminderScheduler.schedule(appContext, product)
                    activeAccountId?.let { accountId ->
                        preferencesFor(accountId).edit()
                            .putString("products", walletProducts.toJson().toString())
                            .apply()
                        cloudRepository?.let { repository ->
                            coroutineScope.launch {
                                runCatching {
                                    repository.synchronize(
                                        accountId,
                                        walletProducts.toList(),
                                        productClaims.values.flatten(),
                                    )
                                }.onFailure {
                                    if (it is CancellationException) throw it
                                    Toast.makeText(
                                        appContext,
                                        "Cloud sync failed. Your device copy is safe; try signing in again later.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                    navController.popBackStack()
                },
            )
        }
        composable(WarrioDestination.ReceiptScan.route) {
            val reviewModel: ManualProductViewModel = viewModel()
            ReceiptScanScreen(
                onBackToWallet = { navController.popBackStack() },
                onReviewProduct = { text ->
                    reviewModel.prepareReceiptReview(text)
                    navController.navigate(WarrioDestination.ReceiptProductReview.route) {
                        launchSingleTop = true
                    }
                },
            )
        }
        dialog(
            route = WarrioDestination.ReceiptProductReview.route,
            dialogProperties = DialogProperties(usePlatformDefaultWidth = false),
        ) { entry ->
            val receiptEntry = remember(entry) {
                navController.getBackStackEntry(WarrioDestination.ReceiptScan.route)
            }
            ManualProductRoute(
                onBack = { navController.popBackStack() },
                onProductCreated = { product ->
                    walletProducts.add(product)
                    WarrantyReminderScheduler.schedule(appContext, product)
                    activeAccountId?.let { accountId ->
                        preferencesFor(accountId).edit()
                            .putString("products", walletProducts.toJson().toString())
                            .apply()
                        cloudRepository?.let { repository ->
                            coroutineScope.launch {
                                runCatching {
                                    repository.synchronize(
                                        accountId,
                                        walletProducts.toList(),
                                        productClaims.values.flatten(),
                                    )
                                }.onFailure {
                                    if (it is CancellationException) throw it
                                    Toast.makeText(
                                        appContext,
                                        "Cloud sync failed. Your device copy is safe; try signing in again later.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                    navController.popBackStack(WarrioDestination.Wallet.route, inclusive = false)
                },
                viewModel = viewModel(viewModelStoreOwner = receiptEntry),
                reviewingReceipt = true,
            )
        }
        composable(WarrioDestination.ProductDetails.route) {
            val product = selectedProduct?.let { selected ->
                walletProducts.firstOrNull { it.id == selected.id } ?: selected
            }
            val accountId = activeAccountId
            val warrantyStatus = key(accountId, product?.id, cloudRepository) {
                val status by produceState<DigitalWarrantyStatus>(DigitalWarrantyStatus.Checking) {
                    value = if (accountId == null || product == null || cloudRepository == null) {
                        DigitalWarrantyStatus.Unavailable
                    } else {
                        try {
                            cloudRepository.readDigitalWarranty(accountId, product.id)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            DigitalWarrantyStatus.Unavailable
                        }
                    }
                }
                status
            }
            val displayedProduct = warrantyStatus.productForDisplay(product)
            ProductDetailsScreen(
                product = displayedProduct,
                documents = displayedProduct?.let { productDocuments[it.id] }.orEmpty(),
                claims = displayedProduct?.let { productClaims[it.id] }.orEmpty(),
                warrantyStatus = warrantyStatus,
                onBack = { navController.popBackStack() },
                onAddDocument = {
                    selectedProduct = displayedProduct
                    navController.navigate(WarrioDestination.AddDocument.route)
                },
                onStartClaim = {
                    selectedProduct = displayedProduct
                    navController.navigate(WarrioDestination.SubmitClaim.route)
                },
            )
        }
        composable(WarrioDestination.AddDocument.route) {
            DocumentUploadScreen(
                productName = selectedProduct?.name,
                onBack = { navController.popBackStack() },
                onAttachDocument = { document ->
                    selectedProduct?.let { product ->
                        attachDocumentToProduct(
                            productDocuments = productDocuments,
                            productId = product.id,
                            document = document,
                        )
                    }
                    navController.popBackStack()
                },
            )
        }
        composable(WarrioDestination.SubmitClaim.route) {
            ClaimSubmissionScreen(
                product = selectedProduct,
                onBack = { navController.popBackStack() },
                onSubmitClaim = { claim ->
                    addClaimToProduct(productClaims, claim)
                    val allClaims = productClaims.values.flatten()
                    val saved = JSONArray().apply {
                        allClaims.forEach { item ->
                            put(JSONObject().apply {
                                put("id", item.id)
                                put("productId", item.productId)
                                put("description", item.description)
                                put("status", item.status.name)
                                put("submittedAtEpochMillis", item.submittedAtEpochMillis)
                            })
                        }
                    }
                    activeAccountId?.let { accountId ->
                        preferencesFor(accountId).edit().putString("claims", saved.toString()).apply()
                        cloudRepository?.let { repository ->
                            coroutineScope.launch {
                                runCatching {
                                    repository.synchronize(
                                        accountId,
                                        walletProducts.toList(),
                                        allClaims,
                                    )
                                }.onFailure {
                                    if (it is CancellationException) throw it
                                    Toast.makeText(
                                        appContext,
                                        "Cloud sync failed. Your device copy is safe; try signing in again later.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                    navController.popBackStack()
                },
            )
        }
    }
}

internal fun accountPreferencesFileName(accountId: String): String =
    "warrio_account_$accountId"

internal const val REMINDER_ACCOUNT_PREFERENCES = "warrio_accounts"
internal const val ACTIVE_REMINDER_ACCOUNT_ID = "active_account_id"

internal fun accountIdsToRestoreAfterBoot(activeAccountId: String?): Set<String> =
    activeAccountId?.takeIf { it.isNotBlank() }?.let { setOf(it) }.orEmpty()

internal fun shouldShowAccountRestoreLoading(
    activeAccountId: String?,
    accountDataLoaded: Boolean,
): Boolean = activeAccountId != null && !accountDataLoaded

internal fun startDestinationForAccount(activeAccountId: String?): String =
    if (activeAccountId.isNullOrBlank()) WarrioDestination.Login.route
    else WarrioDestination.Dashboard.route

internal fun <T> mergeAccountRecords(
    destinationRecords: List<T>,
    importedRecords: List<T>,
    id: (T) -> String,
): List<T> = (destinationRecords + importedRecords).distinctBy(id)

private fun List<WalletProductUiModel>.toJson(): JSONArray = JSONArray().apply {
    forEach { product ->
        put(JSONObject().apply {
            put("id", product.id)
            put("name", product.name)
            put("brand", product.brand)
            put("modelNumber", product.modelNumber)
            put("serialNumber", product.serialNumber)
            put("purchaseDate", product.purchaseDate)
            put("warrantyMonths", product.warrantyMonths)
        })
    }
}

private fun List<WarrantyClaimUiModel>.toClaimsJson(): JSONArray = JSONArray().apply {
    forEach { item ->
        put(JSONObject().apply {
            put("id", item.id)
            put("productId", item.productId)
            put("description", item.description)
            put("status", item.status.name)
            put("submittedAtEpochMillis", item.submittedAtEpochMillis)
        })
    }
}

internal fun loadProducts(
    preferences: android.content.SharedPreferences,
): List<WalletProductUiModel> = runCatching {
    JSONArray(preferences.getString("products", "[]")).let { array ->
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name")
            if (name.isBlank()) return@mapNotNull null
            WalletProductUiModel(
                id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                name = name,
                brand = item.optString("brand"),
                modelNumber = item.optString("modelNumber"),
                serialNumber = item.optString("serialNumber"),
                purchaseDate = item.optString("purchaseDate"),
                warrantyMonths = item.optInt("warrantyMonths"),
            )
        }
    }
}.getOrDefault(emptyList())

private fun loadClaims(
    preferences: android.content.SharedPreferences,
): Map<String, List<WarrantyClaimUiModel>> = runCatching {
    JSONArray(preferences.getString("claims", "[]")).let { array ->
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val productId = item.optString("productId")
            if (productId.isBlank()) return@mapNotNull null
            WarrantyClaimUiModel(
                id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                productId = productId,
                description = item.optString("description"),
                status = runCatching {
                    com.warrio.app.ui.claim.WarrantyClaimStatus.valueOf(item.optString("status"))
                }.getOrDefault(com.warrio.app.ui.claim.WarrantyClaimStatus.SUBMITTED),
                submittedAtEpochMillis = item.optLong("submittedAtEpochMillis", System.currentTimeMillis()),
            )
        }.groupBy { it.productId }
    }
}.getOrDefault(emptyMap())

internal fun attachDocumentToProduct(
    productDocuments: MutableMap<String, List<DocumentAttachmentUiModel>>,
    productId: String,
    document: DocumentAttachmentUiModel,
) {
    productDocuments[productId] = productDocuments[productId].orEmpty() + document
}

@Composable
private fun RetailerRoute(
    access: RetailerAccess,
    repository: RetailerRepository?,
    onBack: () -> Unit,
    content: @Composable (RetailerRepository) -> Unit,
) {
    when {
        access == RetailerAccess.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        access == RetailerAccess.Active && repository != null -> content(repository)
        else -> LaunchedEffect(Unit) { onBack() }
    }
}

sealed class WarrioDestination(val route: String) {
    data object Login : WarrioDestination("login")
    data object Register : WarrioDestination("register")
    data object Dashboard : WarrioDestination("dashboard")
    data object RetailerDashboard : WarrioDestination("retailer-dashboard")
    data object WarrantyQrScan : WarrioDestination("warranty-qr-scan")
    data object Wallet : WarrioDestination("wallet")
    data object ReceiptScan : WarrioDestination("receipt-scan")
    data object ReceiptProductReview : WarrioDestination("receipt-product-review")
    data object AddProduct : WarrioDestination("add-product")
    data object ProductDetails : WarrioDestination("product-details")
    data object AddDocument : WarrioDestination("add-document")
    data object SubmitClaim : WarrioDestination("submit-claim")
}

private fun NavHostController.openDashboard() {
    navigate(WarrioDestination.Dashboard.route) {
        popUpTo(WarrioDestination.Login.route) { inclusive = true }
        launchSingleTop = true
    }
}

private fun NavHostController.openLogin() {
    navigate(WarrioDestination.Login.route) {
        popUpTo(WarrioDestination.Dashboard.route) { inclusive = true }
        launchSingleTop = true
    }
}

