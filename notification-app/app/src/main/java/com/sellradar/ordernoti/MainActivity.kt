package com.sellradar.ordernoti

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1A73E8))) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

private val won = NumberFormat.getNumberInstance(Locale.KOREA)
private fun Long.won() = won.format(this) + "원"

fun isListenerEnabled(ctx: Context): Boolean {
    val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
    val me = ComponentName(ctx, OrderListenerService::class.java)
    return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
}

/** 화면이 다시 보일 때마다 true/false 재확인 (권한 설정 갔다 돌아온 경우) */
@Composable
private fun rememberListenerEnabled(): Boolean {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(isListenerEnabled(ctx)) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { enabled = isListenerEnabled(ctx) }
    }
    return enabled
}

@Composable
private fun App() {
    val enabled = rememberListenerEnabled()
    var tab by remember { mutableIntStateOf(0) }
    val version by Db.changes.collectAsState()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Text(
            "주문알림 정리", fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
        )
        if (!enabled) PermissionCard()
        TabRow(selectedTabIndex = tab) {
            listOf("주문", "요약", "설정").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> OrdersTab(version)
            1 -> SummaryTab(version)
            else -> SettingsTab(version)
        }
    }
}

@Composable
private fun PermissionCard() {
    val ctx = LocalContext.current
    Card(
        Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E5))
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("알림 접근 권한이 필요합니다", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "아래 버튼 → '주문알림 정리'를 켜 주세요.\n" +
                    "'제한된 설정'이라며 안 켜지면: 앱 정보 → 오른쪽 위 ⋮ → '제한된 설정 허용' 후 다시 시도하세요.",
                fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("알림 접근 설정") }
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    )
                }) { Text("앱 정보") }
            }
        }
    }
}

// ───────────────────────── 주문 탭 ─────────────────────────

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
private fun OrdersTab(version: Int) {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    var range by remember { mutableIntStateOf(0) } // 0 오늘, 1 7일, 2 전체
    var showAll by remember { mutableStateOf(false) }
    val since = when (range) {
        0 -> startOfToday()
        1 -> startOfToday() - 6 * 86_400_000L
        else -> 0L
    }
    val rows = remember(version, range, showAll) { db.list(since, showAll) }
    val newOrders = rows.filter { it.type == "신규주문" }
    val total = newOrders.sumOf { it.amount ?: 0L }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("오늘", "7일", "전체").forEachIndexed { i, t ->
                FilterChip(selected = range == i, onClick = { range = i }, label = { Text(t) })
            }
            Spacer(Modifier.weight(1f))
            Text("전체 알림", fontSize = 12.sp)
            Switch(checked = showAll, onCheckedChange = { showAll = it })
        }
        Text(
            "신규주문 ${newOrders.size}건 · ${total.won()}",
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        if (rows.isEmpty()) {
            Text(
                "아직 기록된 알림이 없습니다.\n설정 탭에서 '테스트 주문 추가'로 화면을 확인해 볼 수 있습니다.",
                color = Color.Gray, modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows, key = { it.id }) { OrderCard(it, onDelete = { db.delete(it.id) }) }
        }
    }
}

private val typeColors = mapOf(
    "신규주문" to Color(0xFF1E8E3E), "취소" to Color(0xFFD93025), "반품" to Color(0xFFE37400),
    "교환" to Color(0xFF9334E6), "배송" to Color(0xFF1A73E8), "정산" to Color(0xFF00796B),
    "구매확정" to Color(0xFF5F6368), "문의" to Color(0xFF80868B), "기타" to Color(0xFF80868B),
)

@Composable
private fun OrderCard(r: OrderRow, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val time = remember(r.postedAt) { SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(r.postedAt)) }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable { open = !open }
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.type, color = typeColors[r.type] ?: Color.Gray, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(r.shop, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(time, fontSize = 12.sp, color = Color.Gray)
            }
            val detail = listOfNotNull(
                r.product.takeIf { it.isNotEmpty() },
                r.qty?.let { "${it}개" },
                r.amount?.won(),
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            if (r.orderNo.isNotEmpty()) Text("주문번호 ${r.orderNo}", fontSize = 12.sp, color = Color.Gray)
            if (open || detail.isEmpty()) {
                Text(
                    listOf(r.title, r.text).filter { it.isNotEmpty() }.joinToString("\n"),
                    fontSize = 12.sp, color = Color.DarkGray, modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (open) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${r.app}" + if (r.isOrder) (if (r.synced) " · 시트 전송됨" else "") else "",
                        fontSize = 11.sp, color = Color.Gray
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDelete) { Text("삭제", color = Color(0xFFD93025)) }
                }
            }
        }
    }
}

// ───────────────────────── 요약 탭 ─────────────────────────

@Composable
private fun SummaryTab(version: Int) {
    val ctx = LocalContext.current
    val list = remember(version) { Db.get(ctx).summary() }
    val byDay = list.groupBy { it.day }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (list.isEmpty()) item { Text("최근 31일 주문이 없습니다.", color = Color.Gray, modifier = Modifier.padding(8.dp)) }
        byDay.forEach { (day, shops) ->
            item(key = day) {
                Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        val n = shops.sumOf { it.newOrders }
                        val a = shops.sumOf { it.newAmount }
                        Row {
                            Text(day, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Text("${n}건 · ${a.won()}", fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        shops.forEach { s ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text(s.shop, fontSize = 14.sp)
                                Spacer(Modifier.weight(1f))
                                val extra = buildString {
                                    if (s.cancels > 0) append(" · 취소 ${s.cancels}")
                                    if (s.returns > 0) append(" · 반품 ${s.returns}")
                                }
                                Text("${s.newOrders}건 · ${s.newAmount.won()}$extra", fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── 설정 탭 ─────────────────────────

private data class AppItem(val pkg: String, val label: String, val suggested: Boolean)

private fun launcherApps(ctx: Context): List<AppItem> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .distinctBy { it.first }
        .filter { it.first != ctx.packageName }
        .map { (pkg, label) -> AppItem(pkg, label, OrderParser.looksLikeSellerApp(label, pkg)) }
        .sortedWith(compareBy<AppItem>({ !it.suggested }, { it.label }))
}

@Composable
private fun SettingsTab(version: Int) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val db = remember { Db.get(ctx) }
    var watched by remember { mutableStateOf(prefs.watchedPackages) }
    var url by remember { mutableStateOf(prefs.sheetUrl) }
    var token by remember { mutableStateOf(prefs.sheetToken) }
    var showAllApps by remember { mutableStateOf(false) }
    val apps = remember { launcherApps(ctx) }
    val unsynced = remember(version) { db.unsyncedCount() }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val n = CsvExport.write(ctx, uri)
            Toast.makeText(ctx, "${n}건 저장했습니다", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Section("감시할 앱")
            Text(
                if (watched.isEmpty()) "자동: 판매자 앱으로 보이는 앱(추천 표시)만 감시 중입니다. 직접 고르면 고른 앱만 감시합니다."
                else "${watched.size}개 앱을 감시 중입니다.",
                fontSize = 13.sp, color = Color.Gray
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("추천 외 앱도 보기", fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Switch(checked = showAllApps, onCheckedChange = { showAllApps = it })
            }
        }
        items(apps.filter { showAllApps || it.suggested || it.pkg in watched }, key = { it.pkg }) { app ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    watched = if (app.pkg in watched) watched - app.pkg else watched + app.pkg
                    prefs.watchedPackages = watched
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = app.pkg in watched || (watched.isEmpty() && app.suggested),
                    onCheckedChange = null
                )
                Column(Modifier.padding(start = 8.dp)) {
                    Text(app.label + if (app.suggested) "  (추천)" else "")
                    Text(app.pkg, fontSize = 11.sp, color = Color.Gray)
                }
            }
        }
        item {
            if (apps.none { it.suggested } && !showAllApps) {
                Text("추천할 판매자 앱을 못 찾았습니다. '추천 외 앱도 보기'를 켜고 직접 고르세요.", fontSize = 13.sp)
            }

            Section("구글 시트 연동 (선택)")
            Text(
                "notification-to-sheet/Code.gs 를 웹앱으로 배포한 URL과 토큰을 넣으면 주문을 시트에도 기록합니다. 비워 두면 폰 안에만 저장합니다.",
                fontSize = 13.sp, color = Color.Gray
            )
            OutlinedTextField(
                value = url, onValueChange = { url = it }, label = { Text("웹앱 URL") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
            OutlinedTextField(
                value = token, onValueChange = { token = it }, label = { Text("토큰 (SECRET_TOKEN)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = {
                    prefs.sheetUrl = url; prefs.sheetToken = token
                    Toast.makeText(ctx, "저장했습니다", Toast.LENGTH_SHORT).show()
                }) { Text("저장") }
                OutlinedButton(onClick = {
                    prefs.sheetUrl = url; prefs.sheetToken = token
                    SheetSync.syncPendingAsync(ctx) { sent, failed ->
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            Toast.makeText(
                                ctx, if (failed > 0) "${sent}건 전송, 실패 있음 (URL/네트워크 확인)" else "${sent}건 전송",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }) { Text("지금 보내기 ($unsynced)") }
            }

            Section("데이터")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val day = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(Date())
                    exportLauncher.launch("주문알림_$day.csv")
                }) { Text("CSV로 내보내기") }
                OutlinedButton(onClick = {
                    val title = "신규주문 알림"
                    val text = "[테스트 상품] 1개 주문이 들어왔습니다. 결제금액 12,900원 주문번호 TEST${System.currentTimeMillis() % 100000}"
                    db.insert(System.currentTimeMillis(), "test", "테스트", title, text,
                        OrderParser.parse("테스트", "test", title, text))
                    Toast.makeText(ctx, "주문 탭에 테스트 주문을 추가했습니다", Toast.LENGTH_SHORT).show()
                }) { Text("테스트 주문 추가") }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
}
