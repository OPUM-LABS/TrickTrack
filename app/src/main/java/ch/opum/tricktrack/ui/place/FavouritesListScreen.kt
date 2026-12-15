package ch.opum.tricktrack.ui.place

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Work
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.opum.tricktrack.R
import ch.opum.tricktrack.TripApplication
import ch.opum.tricktrack.data.CarBrandHelper
import ch.opum.tricktrack.data.place.SavedPlace
import ch.opum.tricktrack.ui.ClearableTextField
import ch.opum.tricktrack.ui.DialogAcceptButton
import ch.opum.tricktrack.ui.DialogDeclineButton
import ch.opum.tricktrack.ui.ThousandsSeparatorTransformation
import ch.opum.tricktrack.ui.ViewModelFactory
import ch.opum.tricktrack.ui.clearFocusOnTap
import kotlinx.coroutines.launch

// Data class for the generic list
data class SimpleItem(
    val id: Int, 
    val title: String, 
    val subtitle: String? = null, 
    val brand: String? = null, 
    val odometer: Double = 0.0,
)

@Composable
fun PlacesListScreen(
    onAddPlace: () -> Unit,
    addTrigger: Int = 0,
    onAddTriggerConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val application = context.applicationContext as TripApplication
    val viewModel: FavouritesViewModel = viewModel(
        factory = ViewModelFactory(application)
    )

    val selectedTabIndex by viewModel.selectedTabIndex.collectAsStateWithLifecycle()
    val tabTitles = listOf(
        stringResource(R.string.favourites_tab_places),
        stringResource(R.string.favourites_tab_drivers),
        stringResource(R.string.favourites_tab_companies),
        stringResource(R.string.favourites_tab_vehicles)
    )
    val tabIcons = listOf(
        Icons.Default.LocationOn,
        Icons.Default.Person,
        Icons.Default.Work,
        Icons.Default.DirectionsCar
    )

    val addDriverTitle = stringResource(R.string.favourites_add_driver_title)
    val addCompanyTitle = stringResource(R.string.favourites_add_company_title)
    val addVehicleTitle = stringResource(R.string.favourites_add_vehicle_title)

    var showAddDialog by rememberSaveable { mutableStateOf(value = false) }
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var itemToEdit by remember { mutableStateOf<SimpleItem?>(null) }
    var placeToEdit by remember { mutableStateOf<SavedPlace?>(null) }
    var dialogTitle by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(addTrigger) {
        if (addTrigger > 0) {
            if (selectedTabIndex == 0) {
                onAddPlace()
            } else {
                dialogTitle = when (selectedTabIndex) {
                    1 -> addDriverTitle
                    2 -> addCompanyTitle
                    3 -> addVehicleTitle
                    else -> ""
                }
                showAddDialog = true
            }
            onAddTriggerConsumed()
        }
    }

    Column(modifier = Modifier.fillMaxSize().clearFocusOnTap()) {
        NavigationBar(
            modifier = Modifier.fillMaxWidth(),
            windowInsets = WindowInsets(0, 0, 0, 0)
        ) {
            tabTitles.forEachIndexed { index, title ->
                NavigationBarItem(
                    selected = selectedTabIndex == index,
                    onClick = { viewModel.selectTab(index) },
                    icon = {
                        Icon(
                            imageVector = tabIcons[index],
                            contentDescription = title
                        )
                    },
                    label = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                )
            }
        }

        if (showAddDialog) {
            AddSimpleItemBottomSheet(
                title = dialogTitle,
                onDismiss = { showAddDialog = false },
                onAdd = { name, subtitle, brand, odometer ->
                    when (selectedTabIndex) {
                        1 -> viewModel.addDriver(name)
                        2 -> viewModel.addCompany(name)
                        3 -> viewModel.addVehicle(name, subtitle, brand, odometer)
                    }
                    showAddDialog = false
                },
                isVehicle = selectedTabIndex == 3,
                viewModel = viewModel
            )
        }

        val editItem = itemToEdit
        if (showEditDialog && editItem != null) {
            EditSimpleItemBottomSheet(
                item = editItem,
                title = stringResource(R.string.favourites_edit_item),
                onDismiss = {
                    showEditDialog = false
                    itemToEdit = null
                },
                onSave = { updatedItem ->
                    when (selectedTabIndex) {
                        1 -> viewModel.updateDriver(viewModel.driversList.value.first{it.id == updatedItem.id}.copy(name = updatedItem.title))
                        2 -> viewModel.updateCompany(viewModel.companiesList.value.first{it.id == updatedItem.id}.copy(name = updatedItem.title))
                        3 -> viewModel.updateVehicle(viewModel.vehiclesList.value.first{it.id == updatedItem.id}.copy(licensePlate = updatedItem.title, carModel = updatedItem.subtitle, brand = updatedItem.brand, currentOdometer = updatedItem.odometer))
                    }
                    showEditDialog = false
                    itemToEdit = null
                },
                onDelete = {
                     when (selectedTabIndex) {
                        1 -> viewModel.deleteDriver(viewModel.driversList.value.first{it.id == editItem.id})
                        2 -> viewModel.deleteCompany(viewModel.companiesList.value.first{it.id == editItem.id})
                        3 -> viewModel.deleteVehicle(viewModel.vehiclesList.value.first{it.id == editItem.id})
                    }
                    showEditDialog = false
                    itemToEdit = null
                },
                isVehicle = selectedTabIndex == 3,
                viewModel = viewModel
            )
        }

        val editPlace = placeToEdit
        if (showEditDialog && editPlace != null) {
            AddEditPlaceDialog(
                place = editPlace,
                onDismiss = {
                    showEditDialog = false
                    placeToEdit = null
                },
                onSave = { name, address, lat, lon ->
                    viewModel.updatePlace(editPlace, name, address, lat, lon)
                    showEditDialog = false
                    placeToEdit = null
                },
                onDelete = {
                    viewModel.deletePlace(editPlace)
                    showEditDialog = false
                    placeToEdit = null
                },
                favouritesViewModel = viewModel
            )
        }


        AnimatedContent(
            targetState = selectedTabIndex,
            transitionSpec = {
                fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
            },
            label = "FavouritesCategoryTransition",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { targetTabIndex ->
            when (targetTabIndex) {
                0 -> {
                    val groupedPlaces by viewModel.groupedPlaces.collectAsStateWithLifecycle()
                    SavedPlaceList(
                        groupedFavorites = groupedPlaces,
                        onEditPlace = { place ->
                            placeToEdit = place
                            showEditDialog = true
                        },
                    )
                }
                1 -> {
                    val groupedDrivers by viewModel.groupedDrivers.collectAsStateWithLifecycle()
                    val selectedId by viewModel.selectedDriverId.collectAsStateWithLifecycle()
                    GenericGroupedList(
                        groupedItems = groupedDrivers.mapValues { entry -> entry.value.map { SimpleItem(it.id, it.name) } },
                        onEdit = { item ->
                            itemToEdit = item
                            showEditDialog = true
                        },
                        selectedId = selectedId,
                        onSelect = { id -> viewModel.setDefaultDriver(id) },
                        emptyIcon = Icons.Default.Person,
                        emptyHelpText = stringResource(R.string.favourites_drivers_empty_help),
                        viewModel = viewModel
                    )
                }
                2 -> {
                    val groupedCompanies by viewModel.groupedCompanies.collectAsStateWithLifecycle()
                    val selectedId by viewModel.selectedCompanyId.collectAsStateWithLifecycle()
                    GenericGroupedList(
                        groupedItems = groupedCompanies.mapValues { entry -> entry.value.map { SimpleItem(it.id, it.name) } },
                        onEdit = { item ->
                            itemToEdit = item
                            showEditDialog = true
                        },
                        selectedId = selectedId,
                        onSelect = { id -> viewModel.setDefaultCompany(id) },
                        emptyIcon = Icons.Default.Work,
                        emptyHelpText = stringResource(R.string.favourites_companies_empty_help),
                        viewModel = viewModel
                    )
                }
                3 -> {
                    val groupedVehicles by viewModel.groupedVehicles.collectAsStateWithLifecycle()
                    val selectedId by viewModel.selectedVehicleId.collectAsStateWithLifecycle()
                    GenericGroupedList(
                        groupedItems = groupedVehicles.mapValues { entry -> entry.value.map { SimpleItem(it.id, it.licensePlate, it.carModel, it.brand, it.currentOdometer) } },
                        onEdit = { item ->
                            itemToEdit = item
                            showEditDialog = true
                        },
                        selectedId = selectedId,
                        onSelect = { id -> viewModel.setDefaultVehicle(id) },
                        emptyIcon = Icons.Default.DirectionsCar,
                        emptyHelpText = stringResource(R.string.favourites_vehicles_empty_help),
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrandSelectionField(
    viewModel: FavouritesViewModel,
    onBrandSelected: (String) -> Unit,
    initialBrand: String? = null
) {
    val brandQuery by viewModel.brandQuery.collectAsStateWithLifecycle()
    val filteredBrands by viewModel.filteredBrands.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val localContext = LocalContext.current

    LaunchedEffect(initialBrand) {
        initialBrand?.let {
            viewModel.updateBrandQuery(it)
        }
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = brandQuery,
                onValueChange = {
                    viewModel.updateBrandQuery(it)
                    onBrandSelected(it)
                    expanded = true
                },
                label = { Text(stringResource(R.string.favourites_car_brand_label)) },
                modifier = Modifier
                    .weight(1f)
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, true),
                shape = MaterialTheme.shapes.medium,
                colors = ExposedDropdownMenuDefaults.textFieldColors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (brandQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                viewModel.updateBrandQuery("")
                                onBrandSelected("")
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_text)
                                )
                            }
                        }
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    }
                }
            )

            Spacer(modifier = Modifier.width(8.dp))

            val iconResId = remember(brandQuery) { CarBrandHelper.getBrandIconResId(localContext, brandQuery) }
            
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (iconResId != 0) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (filteredBrands.isNotEmpty()) {
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.exposedDropdownSize()
            ) {
                filteredBrands.forEach { brand ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val itemIconResId = remember(brand) { CarBrandHelper.getBrandIconResId(localContext, brand) }
                                if (itemIconResId != 0) {
                                    Icon(
                                        painter = painterResource(id = itemIconResId),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(brand)
                            }
                        },
                        onClick = {
                            onBrandSelected(brand)
                            viewModel.updateBrandQuery(brand)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSimpleItemBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    onAdd: (String, String?, String?, Double) -> Unit,
    isVehicle: Boolean,
    viewModel: FavouritesViewModel? = null
) {
    var text by rememberSaveable { mutableStateOf("") }
    var subtitle by rememberSaveable { mutableStateOf("") }
    var brand by rememberSaveable { mutableStateOf("") }
    var odometer by rememberSaveable { mutableStateOf("") }

    val distanceUnit by viewModel?.distanceUnit?.collectAsStateWithLifecycle() ?: rememberSaveable { mutableStateOf(ch.opum.tricktrack.data.DistanceUnit.KM) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (isVehicle && viewModel != null) {
            viewModel.updateBrandQuery("")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            
            Spacer(modifier = Modifier.height(24.dp))

            ClearableTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(if (isVehicle) stringResource(R.string.favourites_license_plate_label) else stringResource(R.string.name)) },
                modifier = Modifier.fillMaxWidth(),
                isError = text.isBlank(),
                isFilled = true
            )
            if (isVehicle && viewModel != null) {
                Spacer(modifier = Modifier.height(8.dp))
                BrandSelectionField(
                    viewModel = viewModel,
                    onBrandSelected = { brand = it }
                )
                Spacer(modifier = Modifier.height(8.dp))
                ClearableTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.favourites_car_model_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    isFilled = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextField(
                    value = odometer,
                    onValueChange = { 
                        if (it.length <= 8 && it.all { char -> char.isDigit() }) {
                            odometer = it 
                        }
                    },
                    label = { Text(stringResource(R.string.odometer_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = ThousandsSeparatorTransformation(),
                    suffix = { Text(ch.opum.tricktrack.util.DistanceFormatter.getUnitSuffix(distanceUnit)) },
                    trailingIcon = {
                        if (odometer.isNotEmpty()) {
                            IconButton(onClick = { odometer = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_text)
                                )
                            }
                        }
                    }
                )
            } else if (isVehicle) {
                 Spacer(modifier = Modifier.height(8.dp))
                 ClearableTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.favourites_car_model_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    isFilled = true
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogDeclineButton(onClick = onDismiss)
                Spacer(modifier = Modifier.width(12.dp))
                DialogAcceptButton(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) {
                                onAdd(text, if (isVehicle) subtitle else null, if (isVehicle) brand else null, odometer.toDoubleOrNull() ?: 0.0)
                            }
                        }
                    },
                    enabled = text.isNotBlank()
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSimpleItemBottomSheet(
    item: SimpleItem,
    title: String,
    onDismiss: () -> Unit,
    onSave: (SimpleItem) -> Unit,
    onDelete: () -> Unit,
    isVehicle: Boolean,
    viewModel: FavouritesViewModel? = null
) {
    var text by remember(item) { mutableStateOf(item.title) }
    var subtitle by remember(item) { mutableStateOf(item.subtitle ?: "") }
    var brand by remember { mutableStateOf(item.brand ?: "") }
    var odometer by remember(item) { mutableStateOf(if (item.odometer > 0) item.odometer.toLong().toString() else "") }

    val distanceUnit by viewModel?.distanceUnit?.collectAsStateWithLifecycle() ?: rememberSaveable { mutableStateOf(ch.opum.tricktrack.data.DistanceUnit.KM) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.favourites_delete_item),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            ClearableTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(if (isVehicle) stringResource(R.string.favourites_license_plate_label) else stringResource(R.string.name)) },
                modifier = Modifier.fillMaxWidth(),
                isError = text.isBlank(),
                isFilled = true
            )
            if (isVehicle && viewModel != null) {
                Spacer(modifier = Modifier.height(8.dp))
                BrandSelectionField(
                    viewModel = viewModel,
                    onBrandSelected = { brand = it },
                    initialBrand = brand
                )
                Spacer(modifier = Modifier.height(8.dp))
                ClearableTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.favourites_car_model_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    isFilled = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextField(
                    value = odometer,
                    onValueChange = { 
                        if (it.length <= 8 && it.all { char -> char.isDigit() }) {
                            odometer = it 
                        }
                    },
                    label = { Text(stringResource(R.string.odometer_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = ThousandsSeparatorTransformation(),
                    suffix = { Text(ch.opum.tricktrack.util.DistanceFormatter.getUnitSuffix(distanceUnit)) },
                    trailingIcon = {
                        if (odometer.isNotEmpty()) {
                            IconButton(onClick = { odometer = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_text)
                                )
                            }
                        }
                    }
                )
            } else if (isVehicle) {
                Spacer(modifier = Modifier.height(8.dp))
                ClearableTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text(stringResource(R.string.favourites_car_model_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    isFilled = true
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogDeclineButton(onClick = onDismiss)
                Spacer(modifier = Modifier.width(12.dp))
                DialogAcceptButton(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) {
                                onSave(item.copy(title = text, subtitle = if (isVehicle) subtitle else null, brand = if (isVehicle) brand else null, odometer = odometer.toDoubleOrNull() ?: 0.0))
                            }
                        }
                    },
                    enabled = text.isNotBlank()
                )
            }
        }
    }
}


@Composable
fun GenericGroupedList(
    groupedItems: Map<Char, List<SimpleItem>>,
    onEdit: (SimpleItem) -> Unit,
    selectedId: Int?,
    onSelect: (Int) -> Unit,
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector,
    emptyHelpText: String? = null,
    viewModel: FavouritesViewModel? = null
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val distanceUnit by viewModel?.distanceUnit?.collectAsStateWithLifecycle() ?: rememberSaveable { mutableStateOf(ch.opum.tricktrack.data.DistanceUnit.KM) }

    val groupIndexes = groupedItems.mapValues { entry ->
        var index = 0
        for ((key, value) in groupedItems) {
            if (key == entry.key) break
            index += value.size + 1
        }
        index
    }

    if (groupedItems.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = emptyIcon,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.favourites_no_items),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    if (emptyHelpText != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            emptyHelpText,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f)
            ) {
                var isFirstHeader = true
                groupedItems.forEach { (header, items) ->
                    val showDefaultLabel = isFirstHeader
                    isFirstHeader = false
                    stickyHeader {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = header.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )

                                if (showDefaultLabel) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = stringResource(R.string.favourites_header_default),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(items) { item ->
                        SimpleListItem(
                            item = item,
                            onEdit = { onEdit(item) },
                            isSelected = item.id == selectedId,
                            onSelect = { onSelect(item.id) },
                            distanceUnit = distanceUnit
                        )
                    }
                }
            }

            AlphabetSidebar(
                groupedKeys = groupedItems.keys,
                onLetterClick = { letter ->
                    groupIndexes[letter]?.let { index ->
                        coroutineScope.launch {
                            listState.animateScrollToItem(index)
                        }
                    }
                }
            )
        }
    }
}


@Composable
fun SimpleListItem(
    item: SimpleItem,
    onEdit: () -> Unit,
    isSelected: Boolean,
    onSelect: () -> Unit,
    distanceUnit: ch.opum.tricktrack.data.DistanceUnit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onEdit),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val localContext = LocalContext.current
            val iconResId = item.brand?.let { CarBrandHelper.getBrandIconResId(localContext, it) } ?: 0
            if (iconResId != 0) {
                Icon(
                    painter = painterResource(id = iconResId),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                item.subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.odometer > 0) {
                    Text(
                        text = ch.opum.tricktrack.util.DistanceFormatter.format(item.odometer, distanceUnit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        RadioButton(
            selected = isSelected,
            onClick = onSelect
        )
    }
}


@Composable
fun SavedPlaceList(
    groupedFavorites: Map<Char, List<SavedPlace>>,
    onEditPlace: (SavedPlace) -> Unit
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val groupIndexes = groupedFavorites.mapValues { entry ->
        var index = 0
        for ((key, value) in groupedFavorites) {
            if (key == entry.key) break
            index += value.size + 1
        }
        index
    }

    if (groupedFavorites.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.favourites_no_items),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.favourites_places_empty_help),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f)
            ) {
                groupedFavorites.forEach { (header, items) ->
                    stickyHeader {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = header.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                    itemsIndexed(items) { _, place ->
                        PlaceItem(
                            place = place,
                            onEdit = { onEditPlace(place) }
                        )
                    }
                }
            }

            AlphabetSidebar(
                groupedKeys = groupedFavorites.keys,
                onLetterClick = { letter ->
                    groupIndexes[letter]?.let { index ->
                        coroutineScope.launch {
                            listState.animateScrollToItem(index)
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun AlphabetSidebar(
    groupedKeys: Set<Char>,
    onLetterClick: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ('A'..'Z').forEach { letter ->
            val isEnabled = groupedKeys.contains(letter)
            Text(
                text = letter.toString(),
                color = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .clickable(enabled = isEnabled) { onLetterClick(letter) }
                    .padding(vertical = 2.dp)
            )
        }
    }
}


@Composable
fun PlaceItem(place: SavedPlace, onEdit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 8.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val addressParts = place.address.split(",", limit = 2)
            val street = addressParts.getOrNull(0)?.trim() ?: place.address
            val city = addressParts.getOrNull(1)?.trim() ?: ""

            Text(
                text = place.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = street,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (city.isNotEmpty()) {
                Text(
                    text = city,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
