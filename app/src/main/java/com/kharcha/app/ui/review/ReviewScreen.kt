package com.kharcha.app.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.AppContainer
import com.kharcha.app.data.ReviewEntity
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.KCard
import com.kharcha.app.ui.components.SecondaryButton
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.util.Months
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(c: AppContainer, onBack: () -> Unit, onAddFrom: (ReviewEntity) -> Unit) {
    val k = K.c
    val scope = rememberCoroutineScope()
    val list = c.db.review().observeAll().collectAsStateWithLifecycle(emptyList()).value
    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = k.ink) }
                Text("Needs review", style = KType.title, color = k.ink)
            }
            Text(
                "These look like bank transactions, but something was unclear. Add them yourself or dismiss them, nothing is counted until you do.",
                style = KType.small, color = k.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        if (list.isEmpty()) item { EmptyState("All clear", "Every bank message was read successfully.") }
        items(list, key = { it.id }) { r ->
            KCard(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), padding = PaddingValues(16.dp)) {
                Row {
                    Text(r.sender, style = KType.smallM, color = k.ink, modifier = Modifier.weight(1f))
                    Text(Months.full(r.timestamp), style = KType.tiny, color = k.muted)
                }
                Text(r.reason, style = KType.small, color = k.warn, modifier = Modifier.padding(top = 4.dp))
                Text(r.body, style = KType.tiny.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp), color = k.muted, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Add as transaction", onClick = { onAddFrom(r); scope.launch { c.repository.dismissReview(r.id) } })
                    SecondaryButton("Dismiss", onClick = { scope.launch { c.repository.dismissReview(r.id) } })
                }
            }
        }
    }
}
