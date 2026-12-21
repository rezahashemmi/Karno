package ir.karno.todo

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import com.ibm.icu.util.PersianCalendar
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

private val Charcoal = Color(0xFF263238)
private val Gold = Color(0xFFF4C95D)
private val BorderGold = Color(0xFFD6A94D)
private val Ink = Color(0xFF30383B)
private val Canvas = Color(0xFFF7F7F5)
private val KarnoFont = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold)
)

private data class KarnoTask(
    val id: Long,
    val title: String,
    val date: String,
    val priority: String,
    val category: String,
    val notes: String,
    val status: String,
    val reminder: Boolean,
    val time: String
)

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        setContent { KarnoApp(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KarnoApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("karno_store", Context.MODE_PRIVATE) }
    var tasks by remember { mutableStateOf(loadTasks(prefs)) }
    var page by remember { mutableStateOf("today") }
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("همه") }
    var categoryFilter by remember { mutableStateOf("همه") }
    var priorityFilter by remember { mutableStateOf("همه") }
    var sortMode by remember { mutableStateOf("اولویت") }
    var dateScope by remember { mutableStateOf("همه تاریخ‌ها") }
    var rangeStart by remember { mutableStateOf(todayPlaceholder()) }
    var rangeEnd by remember { mutableStateOf(todayPlaceholder()) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<KarnoTask?>(null) }
    var greeting by remember { mutableStateOf(prefs.getString("greeting", "روز خوبی داشته باشی!") ?: "روز خوبی داشته باشی!") }
    var showGreeting by remember { mutableStateOf(prefs.getBoolean("show_greeting", true)) }
    val today = remember { jalaliToday() }
    var selectedCalendarDate by remember { mutableStateOf(today) }
    var calendarMonth by remember { mutableStateOf(today.take(7)) }
    val categories = remember { mutableStateListOf<String>().apply {
        val stored = prefs.getString("categories", null)
        if (stored.isNullOrBlank()) addAll(listOf("شخصی", "کاری", "خرید", "مالی", "سایر"))
        else try { addAll(JSONArray(stored).let { a -> (0 until a.length()).map { a.getString(it) } }) }
        catch (_: Exception) { addAll(listOf("شخصی", "کاری", "خرید", "مالی", "سایر")) }
    } }
    var showCategoryEditor by remember { mutableStateOf(false) }
    var categoryDraft by remember { mutableStateOf("") }
    var categoryOld by remember { mutableStateOf<String?>(null) }
    val categoryColors = remember { mutableStateMapOf<String, Long>().apply {
        categories.forEachIndexed { index, name ->
            put(name, prefs.getLong("category_color_$name", listOf(0xFF547C8AL, 0xFFB87955L, 0xFF719477L, 0xFF8A78A8L, 0xFFC19A42L)[index % 5]))
        }
    } }
    var categoryDraftColor by remember { mutableLongStateOf(0xFF547C8AL) }
    var showDeleteCategory by remember { mutableStateOf<String?>(null) }
    var notificationsEnabled by remember { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }

    fun saveCategories() { prefs.edit().putString("categories", JSONArray(categories).toString()).apply() }

    fun save(updated: List<KarnoTask>) {
        tasks = updated
        prefs.edit().putString("tasks", JSONArray().apply {
            updated.forEach { t -> put(JSONObject().apply {
                put("id", t.id); put("title", t.title); put("date", t.date); put("priority", t.priority)
                put("category", t.category); put("notes", t.notes); put("status", t.status)
                put("reminder", t.reminder); put("time", t.time)
            }) }
        }.toString()).apply()
    }

    val visible = tasks.filter { task ->
        val matchesPage = when (page) {
            "today" -> task.date == today
            "calendar" -> task.date == selectedCalendarDate
            else -> true
        }
        val dateMatches = if (page != "all") true else when (dateScope) {
            "امروز" -> task.date == today
            "این ماه" -> task.date.take(7) == today.take(7)
            "بازه دلخواه" -> task.date >= rangeStart && task.date <= rangeEnd
            "این هفته" -> {
                val start = jalaliWeekStart(today)
                val end = shiftJalaliDate(start, 6)
                task.date >= start && task.date <= end
            }
            else -> true
        }
        matchesPage && dateMatches && task.title.contains(search, true) &&
            (statusFilter == "همه" || task.status == statusFilter) &&
            (categoryFilter == "همه" || task.category == categoryFilter) &&
            (priorityFilter == "همه" || task.priority == priorityFilter)
    }.sortedWith(when (sortMode) {
        "تاریخ" -> compareBy<KarnoTask>({ it.status == "انجام‌شده" }, { it.date }, { if (it.time.isBlank()) "99:99" else it.time })
        "زمان ثبت" -> compareBy<KarnoTask>({ it.status == "انجام‌شده" }, { -it.id })
        else -> compareBy<KarnoTask>({ it.status == "انجام‌شده" }, { priorityRank(it.priority) }, { if (it.time.isBlank()) "99:99" else it.time })
    })

    MaterialTheme(
        colorScheme = lightColorScheme(primary = Charcoal, secondary = Gold, background = Canvas, surface = Color.White, onSurface = Ink)
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = KarnoFont)
        ) {
            Scaffold(
                containerColor = Canvas,
                floatingActionButton = {
                    if (page != "settings") FloatingActionButton(
                        onClick = { editing = null; showEditor = true },
                        containerColor = Charcoal, contentColor = Gold,
                        shape = RoundedCornerShape(18.dp)
                    ) { Icon(Icons.Default.Add, contentDescription = "افزودن کار") }
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White, tonalElevation = 2.dp) {
                        NavigationBarItem(selected = page == "today", onClick = { page = "today" }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("امروز") })
                        NavigationBarItem(selected = page == "all", onClick = { page = "all" }, icon = { Icon(Icons.Default.List, null) }, label = { Text("همه کارها") })
                        NavigationBarItem(selected = page == "calendar", onClick = { page = "calendar" }, icon = { Icon(Icons.Default.CalendarMonth, null) }, label = { Text("تقویم") })
                        NavigationBarItem(selected = page == "settings", onClick = { page = "settings" }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("تنظیمات") })
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                    Spacer(Modifier.height(18.dp))
                    if (page == "settings") {
                        Text("تنظیمات", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Charcoal)
                        Spacer(Modifier.height(20.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Text("پیام خوشامدگویی", fontWeight = FontWeight.SemiBold, color = Ink)
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(value = greeting, onValueChange = { greeting = it; prefs.edit().putString("greeting", it).apply() }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("نمایش پیام در صفحه امروز", modifier = Modifier.weight(1f))
                                    Switch(checked = showGreeting, onCheckedChange = { showGreeting = it; prefs.edit().putBoolean("show_greeting", it).apply() })
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("اعلان‌ها و یادآوری‌ها", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Switch(checked = notificationsEnabled, onCheckedChange = {
                                notificationsEnabled = it
                                prefs.edit().putBoolean("notifications_enabled", it).apply()
                                tasks.forEach { task ->
                                    cancelReminder(context, task.id)
                                    if (it && task.reminder && task.status != "انجام‌شده") scheduleReminder(context, task)
                                }
                            })
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("دسته‌بندی‌ها", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { categoryOld = null; categoryDraft = ""; categoryDraftColor = 0xFF547C8AL; showCategoryEditor = true }) { Text("افزودن") }
                        }
                        categories.forEach { cat ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Box(Modifier.size(10.dp).background(Color(categoryColors[cat] ?: 0xFF547C8AL), RoundedCornerShape(50)))
                                Spacer(Modifier.width(8.dp))
                                Text(cat, modifier = Modifier.weight(1f), color = Ink)
                                TextButton(onClick = { categoryOld = cat; categoryDraft = cat; categoryDraftColor = categoryColors[cat] ?: 0xFF547C8AL; showCategoryEditor = true }) { Text("ویرایش") }
                                TextButton(onClick = { showDeleteCategory = cat }) { Text("حذف", color = Color(0xFFB44A43)) }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("اطلاعات برنامه", fontWeight = FontWeight.SemiBold)
                        Text("کارنو ۱٫۰٫۰  |  ذخیره‌سازی محلی و آفلاین", color = Color.Gray, fontSize = 13.sp)
                    } else {
                        Text(if (page == "today") "کارهای امروز" else if (page == "calendar") "تقویم کارها" else "همه کارها", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Charcoal)
                        Text(toPersianDigits(if (page == "calendar") selectedCalendarDate else today), color = Color.Gray, fontSize = 13.sp)
                        if (page == "calendar") {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                elevation = CardDefaults.cardElevation(1.dp)
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { calendarMonth = shiftJalaliMonth(calendarMonth, -1) }) { Text("ماه قبل") }
                                        Spacer(Modifier.weight(1f))
                                        Text(toPersianDigits(calendarMonth), color = Charcoal, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = { calendarMonth = shiftJalaliMonth(calendarMonth, 1) }) { Text("ماه بعد") }
                                    }
                                    Row {
                                        listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { dayName ->
                                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                Text(dayName, color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                    val monthDays = remember(calendarMonth) { jalaliMonthGrid(calendarMonth) }
                                    monthDays.chunked(7).forEach { week ->
                                        Row {
                                            week.forEach { day ->
                                                val dateValue = day?.let { "$calendarMonth/${"%02d".format(it)}" }
                                                val selected = dateValue == selectedCalendarDate
                                                val hasTasks = dateValue != null && tasks.any { it.date == dateValue }
                                                Box(
                                                    Modifier.weight(1f).aspectRatio(1f).padding(2.dp)
                                                        .background(if (selected) Charcoal else if (hasTasks) Color(0xFFFFF4D6) else Canvas, RoundedCornerShape(10.dp))
                                                        .clickable(enabled = day != null) { selectedCalendarDate = dateValue!! },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (day != null) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                                        Text(toPersianDigits(day.toString()), color = if (selected) Gold else Ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                                        if (hasTasks) Box(Modifier.padding(top = 2.dp).size(4.dp).background(if (selected) Gold else BorderGold, RoundedCornerShape(50)))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("تاریخ انتخاب‌شده: ${toPersianDigits(selectedCalendarDate)}", modifier = Modifier.weight(1f), color = Ink, fontSize = 12.sp)
                                        TextButton(onClick = { selectedCalendarDate = today; calendarMonth = today.take(7) }) { Text("امروز") }
                                    }
                                }
                            }
                        }
                        if (page == "today" && showGreeting) {
                            Spacer(Modifier.height(12.dp))
                            Card(colors = CardDefaults.cardColors(containerColor = Charcoal), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(greeting, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                                        Text("${tasks.count { it.date == today && it.status != "انجام‌شده" }} کار باقی‌مانده", color = Gold, fontSize = 13.sp)
                                    }
                                    Icon(Icons.Default.CheckCircle, null, tint = Gold, modifier = Modifier.size(30.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (page != "today") {
                            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("جست‌وجوی عنوان") })
                            Spacer(Modifier.height(8.dp))
                            ChoiceField("مرتب‌سازی", sortMode, listOf("اولویت", "تاریخ", "زمان ثبت")) { sortMode = it }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("همه تاریخ‌ها", "امروز", "این هفته", "این ماه", "بازه دلخواه").forEach { scope ->
                                    FilterChip(selected = dateScope == scope, onClick = { dateScope = scope }, label = { Text(scope) })
                                }
                            }
                            if (dateScope == "بازه دلخواه") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = toPersianDigits(rangeStart), onValueChange = { normalizeDateOrNull(it)?.let { v -> rangeStart = v } }, label = { Text("از تاریخ") }, modifier = Modifier.weight(1f), singleLine = true)
                                    OutlinedTextField(value = toPersianDigits(rangeEnd), onValueChange = { normalizeDateOrNull(it)?.let { v -> rangeEnd = v } }, label = { Text("تا تاریخ") }, modifier = Modifier.weight(1f), singleLine = true)
                                }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = statusFilter == "همه", onClick = { statusFilter = "همه" }, label = { Text("همه") })
                                FilterChip(selected = statusFilter == "انجام‌نشده", onClick = { statusFilter = "انجام‌نشده" }, label = { Text("انجام‌نشده") })
                                FilterChip(selected = statusFilter == "در حال انجام", onClick = { statusFilter = "در حال انجام" }, label = { Text("در حال انجام") })
                                FilterChip(selected = statusFilter == "انجام‌شده", onClick = { statusFilter = "انجام‌شده" }, label = { Text("انجام‌شده") })
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = priorityFilter == "همه", onClick = { priorityFilter = "همه" }, label = { Text("همه اولویت‌ها") })
                                listOf("زیاد", "متوسط", "کم").forEach { p -> FilterChip(selected = priorityFilter == p, onClick = { priorityFilter = p }, label = { Text(p) }) }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = categoryFilter == "همه", onClick = { categoryFilter = "همه" }, label = { Text("همه دسته‌ها") })
                                categories.forEach { cat -> FilterChip(selected = categoryFilter == cat, onClick = { categoryFilter = cat }, label = { Text(cat) }) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (visible.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text(if (page == "today") "امروز کاری نداری" else "کاری برای نمایش وجود ندارد", color = Color.Gray)
                            }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(visible, key = { it.id }) { task ->
                                    TaskCard(task = task, categoryColor = Color(categoryColors[task.category] ?: 0xFF547C8AL),
                                        onToggle = {
                                            val updated = tasks.map { if (it.id == task.id) it.copy(status = nextStatus(it.status)) else it }
                                            save(updated)
                                            cancelReminder(context, task.id)
                                            val changed = updated.firstOrNull { it.id == task.id }
                                            if (notificationsEnabled && changed?.reminder == true && changed.status != "انجام‌شده") scheduleReminder(context, changed)
                                        },
                                        onEdit = { editing = task; showEditor = true },
                                        onDelete = { cancelReminder(context, task.id); save(tasks.filterNot { it.id == task.id }) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCategoryEditor) {
        AlertDialog(
            onDismissRequest = { showCategoryEditor = false },
            title = { Text(if (categoryOld == null) "دسته‌بندی جدید" else "ویرایش دسته‌بندی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = categoryDraft, onValueChange = { categoryDraft = it }, label = { Text("نام دسته‌بندی") }, singleLine = true)
                    Text("رنگ دسته‌بندی")
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        listOf(0xFF547C8AL, 0xFFB87955L, 0xFF719477L, 0xFF8A78A8L, 0xFFC19A42L, 0xFFB56F83L).forEach { shade ->
                            Box(Modifier.size(30.dp).background(Color(shade), RoundedCornerShape(50)).clickable { categoryDraftColor = shade }, contentAlignment = Alignment.Center) {
                                if (categoryDraftColor == shade) Icon(Icons.Default.CheckCircle, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                val name = categoryDraft.trim()
                if (name.isNotEmpty()) {
                    if (categoryOld == null) { if (!categories.contains(name)) categories.add(name) }
                    else {
                        val old = categoryOld!!
                        val index = categories.indexOf(old)
                        if (index >= 0 && (name == old || !categories.contains(name))) categories[index] = name
                        categoryColors.remove(old)
                        prefs.edit().remove("category_color_$old").apply()
                        tasks = tasks.map { if (it.category == old) it.copy(category = name) else it }
                        save(tasks)
                    }
                    categoryColors[name] = categoryDraftColor
                    prefs.edit().putLong("category_color_$name", categoryDraftColor).apply()
                    saveCategories()
                }
                showCategoryEditor = false
            }) { Text("ذخیره") } },
            dismissButton = { TextButton(onClick = { showCategoryEditor = false }) { Text("انصراف") } }
        )
    }
    if (showDeleteCategory != null) {
        val target = showDeleteCategory!!
        AlertDialog(
            onDismissRequest = { showDeleteCategory = null },
            title = { Text("حذف دسته‌بندی") },
            text = { Text("دسته «$target» حذف شود؟ کارهای مرتبط باقی می‌مانند و دسته‌بندی آن‌ها برداشته می‌شود.") },
            confirmButton = { TextButton(onClick = {
                categories.remove(target)
                categoryColors.remove(target)
                prefs.edit().remove("category_color_$target").apply()
                tasks = tasks.map { if (it.category == target) it.copy(category = "") else it }
                save(tasks); saveCategories(); showDeleteCategory = null
            }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { showDeleteCategory = null }) { Text("انصراف") } }
        )
    }
    if (showEditor) {
        TaskEditor(initial = editing, categories = categories.toList(), onDismiss = { showEditor = false }, onSave = { item ->
            val updated = if (editing == null) tasks + item else tasks.map { if (it.id == item.id) item else it }
            save(updated)
            cancelReminder(context, item.id)
            if (notificationsEnabled && item.reminder && item.time.matches(Regex("\\d{2}:\\d{2}"))) scheduleReminder(context, item)
            showEditor = false
        })
    }
}

@Composable
private fun TaskCard(task: KarnoTask, categoryColor: Color, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val overdue = task.date < jalaliToday() && task.status != "انجام‌شده"
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(1.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = task.status == "انجام‌شده", onCheckedChange = { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = Charcoal, checkmarkColor = Gold))
            Column(Modifier.weight(1f).clickable { onEdit() }) {
                Text(task.title, fontWeight = FontWeight.SemiBold, color = if (task.status == "انجام‌شده") Color.Gray else Ink)
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(categoryColor, RoundedCornerShape(50)))
                    Spacer(Modifier.width(5.dp))
                    Text("${toPersianDigits(task.date)}  •  ${task.category}  •  ${task.priority}${if (task.time.isNotBlank()) "  •  ${toPersianDigits(task.time)}" else ""}", fontSize = 11.sp, color = if (overdue) Color(0xFFB44A43) else Color.Gray)
                }
                if (overdue) Text("عقب‌افتاده", fontSize = 11.sp, color = Color(0xFFB44A43))
                else if (task.status != "انجام‌نشده") Text(task.status, fontSize = 11.sp, color = BorderGold)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "ویرایش", tint = Color.Gray) }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "حذف", tint = Color.Gray) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskEditor(initial: KarnoTask?, categories: List<String>, onDismiss: () -> Unit, onSave: (KarnoTask) -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var date by remember { mutableStateOf(toPersianDigits(initial?.date ?: jalaliToday())) }
    var priority by remember { mutableStateOf(initial?.priority ?: "متوسط") }
    var category by remember { mutableStateOf(initial?.category ?: "شخصی") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var status by remember { mutableStateOf(initial?.status ?: "انجام‌نشده") }
    var reminder by remember { mutableStateOf(initial?.reminder ?: false) }
    var time by remember { mutableStateOf(initial?.time ?: "09:00") }
    var more by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Canvas,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderGold) }
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (initial == null) "افزودن کار" else "ویرایش کار", color = Charcoal, fontWeight = FontWeight.Bold, fontSize = 20.sp)

                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان کار *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = date, onValueChange = {}, readOnly = true, label = { Text("تاریخ انجام") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showDatePicker = true }) { Icon(Icons.Default.CalendarMonth, contentDescription = "انتخاب تاریخ", tint = Charcoal) }
                }
                ChoiceField("اولویت", priority, listOf("زیاد", "متوسط", "کم")) { priority = it }
                ChoiceField("دسته‌بندی", category, categories) { category = it }
                ChoiceField("وضعیت", status, listOf("انجام‌نشده", "در حال انجام", "انجام‌شده")) { status = it }
                TextButton(onClick = { more = !more }) { Text(if (more) "بستن گزینه‌های بیشتر" else "گزینه‌های بیشتر") }
                if (more) {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("توضیحات") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = reminder, onCheckedChange = { reminder = it })
                        Text("یادآوری برای این کار")
                    }
                    if (reminder) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = toPersianDigits(time), onValueChange = {}, readOnly = true, label = { Text("ساعت یادآوری") }, singleLine = true, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val hm = time.split(":").mapNotNull { it.toIntOrNull() }
                            TimePickerDialog(context, { _, hour, minute -> time = "%02d:%02d".format(hour, minute) }, hm.getOrElse(0) { 9 }, hm.getOrElse(1) { 0 }, true).show()
                        }) { Icon(Icons.Default.AccessTime, contentDescription = "انتخاب ساعت", tint = Charcoal) }
                    }
                }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("انصراف") }
                Button(
                    enabled = title.isNotBlank() && date.matches(Regex("[0-9۰-۹]{4}/[0-9۰-۹]{1,2}/[0-9۰-۹]{1,2}")),
                    onClick = { onSave(KarnoTask(initial?.id ?: System.currentTimeMillis(), title.trim(), normalizeDate(date), priority, category, notes, status, reminder, time)) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Charcoal, contentColor = Gold)
                ) { Text("ذخیره کار") }
            }
        }
    }
    if (showDatePicker) {
        JalaliDatePickerDialog(
            initialDate = normalizeDateOrNull(date) ?: jalaliToday(),
            onDismiss = { showDatePicker = false },
            onSelect = { date = toPersianDigits(it); showDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JalaliDatePickerDialog(initialDate: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    var month by remember { mutableStateOf(initialDate.take(7)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("انتخاب تاریخ شمسی", color = Charcoal, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = shiftJalaliMonth(month, -1) }) { Text("قبل") }
                    Spacer(Modifier.weight(1f))
                    Text(toPersianDigits(month), fontWeight = FontWeight.Bold, color = Charcoal)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { month = shiftJalaliMonth(month, 1) }) { Text("بعد") }
                }
                Row {
                    listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { label ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(label, color = Color.Gray, fontSize = 11.sp) }
                    }
                }
                jalaliMonthGrid(month).chunked(7).forEach { week ->
                    Row {
                        week.forEach { day ->
                            Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)
                                .background(if (day != null && "$month/${"%02d".format(day)}" == initialDate) Charcoal else Canvas, RoundedCornerShape(8.dp))
                                .clickable(enabled = day != null) { onSelect("$month/${"%02d".format(day)}") },
                                contentAlignment = Alignment.Center) {
                                if (day != null) Text(toPersianDigits(day.toString()), color = if ("$month/${"%02d".format(day)}" == initialDate) Gold else Ink)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(jalaliToday()) }) { Text("امروز") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}

@Composable
private fun ChoiceField(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, modifier = Modifier.fillMaxWidth().clickable { expanded = true })
        Box(Modifier.matchParentSize().clickable { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false }) }
        }
    }
}

private fun loadTasks(prefs: android.content.SharedPreferences): List<KarnoTask> {
    return try {
        val array = JSONArray(prefs.getString("tasks", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            KarnoTask(o.optLong("id"), o.optString("title"), o.optString("date"), o.optString("priority", "متوسط"), o.optString("category", "شخصی"), o.optString("notes"), o.optString("status", "انجام‌نشده"), o.optBoolean("reminder"), o.optString("time"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun todayPlaceholder(): String = jalaliToday()
private fun jalaliWeekStart(date: String): String = try {
    val p = Regex("/").split(date).map { it.toInt() }
    val pc = PersianCalendar().apply { clear(); set(PersianCalendar.YEAR,p[0]); set(PersianCalendar.MONTH,p[1]-1); set(PersianCalendar.DAY_OF_MONTH,p[2]) }
    val offset = pc.get(PersianCalendar.DAY_OF_WEEK) % 7
    pc.add(PersianCalendar.DAY_OF_MONTH, -offset)
    "%04d/%02d/%02d".format(pc.get(PersianCalendar.YEAR), pc.get(PersianCalendar.MONTH)+1, pc.get(PersianCalendar.DAY_OF_MONTH))
} catch (_: Exception) { date }
private fun normalizeDateOrNull(value: String): String? = try {
    val digits = value.map { if (it in '۰'..'۹') (it.code - 1728).toChar() else it }
    val p = digits.split('/')
    if (p.size != 3) null else {
        val y = p[0].toInt(); val m = p[1].toInt(); val d = p[2].toInt()
        if (y !in 1300..1500 || m !in 1..12 || d !in 1..31) null else "%04d/%02d/%02d".format(y,m,d)
    }
} catch (_: Exception) { null }
private fun shiftJalaliDate(date: String, delta: Int): String = try {
    val p = Regex("/").split(date).map { it.toInt() }
    val pc = PersianCalendar().apply { clear(); set(PersianCalendar.YEAR,p[0]); set(PersianCalendar.MONTH,p[1]-1); set(PersianCalendar.DAY_OF_MONTH,p[2]); add(PersianCalendar.DAY_OF_MONTH,delta) }
    "%04d/%02d/%02d".format(pc.get(PersianCalendar.YEAR), pc.get(PersianCalendar.MONTH)+1, pc.get(PersianCalendar.DAY_OF_MONTH))
} catch (_: Exception) { date }
private fun shiftJalaliMonth(month: String, delta: Int): String = try {
    val p = Regex("/").split(date).map { it.toInt() }
    val pc = PersianCalendar().apply { clear(); set(PersianCalendar.YEAR, p[0]); set(PersianCalendar.MONTH, p[1] - 1); set(PersianCalendar.DAY_OF_MONTH, 1); add(PersianCalendar.MONTH, delta) }
    "%04d/%02d".format(pc.get(PersianCalendar.YEAR), pc.get(PersianCalendar.MONTH) + 1)
} catch (_: Exception) { month }
private fun jalaliMonthGrid(month: String): List<Int?> = try {
    val p = Regex("/").split(month).map { it.toInt() }
    val pc = PersianCalendar().apply { clear(); set(PersianCalendar.YEAR, p[0]); set(PersianCalendar.MONTH, p[1] - 1); set(PersianCalendar.DAY_OF_MONTH, 1) }
    val offset = pc.get(PersianCalendar.DAY_OF_WEEK) % 7 // Saturday is the first column.
    val count = pc.getActualMaximum(PersianCalendar.DAY_OF_MONTH)
    (List<Int?>(offset) { null } + (1..count).map { it as Int? }).let { cells -> cells + List((7 - cells.size % 7) % 7) { null } }
} catch (_: Exception) { emptyList() }

private fun priorityRank(value: String) = when (value) { "زیاد" -> 0; "متوسط" -> 1; else -> 2 }
private fun nextStatus(value: String) = when (value) { "انجام‌نشده" -> "در حال انجام"; "در حال انجام" -> "انجام‌شده"; else -> "انجام‌نشده" }
private fun normalizeDate(value: String): String {
    val p = value.replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4').replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9').split('/')
    return "%04d/%02d/%02d".format(p[0].toInt(), p[1].toInt(), p[2].toInt())
}
private fun jalaliToday(): String {
    val pc = PersianCalendar()
    return "%04d/%02d/%02d".format(pc.get(PersianCalendar.YEAR), pc.get(PersianCalendar.MONTH) + 1, pc.get(PersianCalendar.DAY_OF_MONTH))
}
private fun toPersianDigits(value: String): String = value.map { ch -> if (ch in '0'..'9') (ch.code + 1728).toChar() else ch }.joinToString("")
private fun cancelReminder(context: Context, id: Long) {
    val intent = Intent(context, ReminderReceiver::class.java)
    val pending = PendingIntent.getBroadcast(context, id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
}
private fun scheduleReminder(context: Context, task: KarnoTask) {
    try {
        val parts = task.date.split("/").map { it.toInt() }
        val hm = task.time.split(":").map { it.toInt() }
        if (parts.size != 3 || hm.size != 2 || hm[0] !in 0..23 || hm[1] !in 0..59) return
        val pc = PersianCalendar().apply {
            clear(); set(PersianCalendar.YEAR, parts[0]); set(PersianCalendar.MONTH, parts[1] - 1)
            set(PersianCalendar.DAY_OF_MONTH, parts[2]); set(PersianCalendar.HOUR_OF_DAY, hm[0]); set(PersianCalendar.MINUTE, hm[1]); set(PersianCalendar.SECOND, 0)
        }
        if (pc.timeInMillis <= System.currentTimeMillis()) return
        val intent = Intent(context, ReminderReceiver::class.java).putExtra("title", task.title).putExtra("id", task.id.toInt())
        val pending = PendingIntent.getBroadcast(context, task.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, pc.timeInMillis, pending)
    } catch (_: Exception) { }
}
