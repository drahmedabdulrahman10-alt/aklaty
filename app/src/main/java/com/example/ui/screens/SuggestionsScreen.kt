package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AiMealIdea
import com.example.data.model.MealSuggestion
import com.example.data.model.MealType
import com.example.ui.AklatyUiState
import com.example.ui.AiFeatureState
import com.example.ui.components.AklatyCard
import com.example.ui.components.MealBadge
import com.example.ui.components.MealFilterPill
import com.example.ui.components.SpeakCircleButton
import com.example.ui.theme.LocalAklatyColors
import kotlin.math.abs

@Composable
fun SuggestionsScreen(
    state: AklatyUiState,
    aiState: AiFeatureState,
    onSelectMealFilter: (MealType?) -> Unit,
    onLogOfflineSuggestion: (MealSuggestion) -> Unit,
    onLogAiMealIdea: (AiMealIdea) -> Unit,
    onRequestAiSuggestions: () -> Unit,
    onSpeakText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val big = state.settings.bigVisualMode
    val semantic = LocalAklatyColors.current

    val combos = state.offlineSuggestions.filter { it.isCombo }
    val singles = state.offlineSuggestions.filter { !it.isCombo }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Dynamic Remaining Calories Header Banner
        item(key = "remaining_banner") {
            val isOver = state.remainingKcal < 0
            val bannerGradient = if (isOver) {
                listOf(semantic.rose, Color(0xFFBE123C))
            } else {
                listOf(MaterialTheme.colorScheme.primary, Color(0xFF0D9488))
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .background(Brush.linearGradient(bannerGradient))
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isOver) "تجاوزت هدفك اليومي بـ" else "السعرات المتبقية ليك دلوقتي",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = "${abs(state.remainingKcal)} سعر حراري",
                                fontSize = if (big) 32.sp else 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (isOver) "اختار حاجة خفيفة جداً لو لسه جعان"
                                else "ومتبقي حوالي ${state.remainingProtein} جم بروتين",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                        Text(text = "🍲", fontSize = if (big) 48.sp else 40.sp)
                    }
                }
            }
        }

        // 2. Meal Filter Pills (عشاء / غداء / فطار / سناك / الكل)
        item(key = "suggestion_filters") {
            val orderedFilters = listOf(
                null to "الكل",
                MealType.DINNER to "🌙 عشاء",
                MealType.LUNCH to "🍽️ غداء",
                MealType.BREAKFAST to "☀️ فطار",
                MealType.SNACK to "🍎 سناك"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(orderedFilters) { (meal, label) ->
                    MealFilterPill(
                        label = label,
                        selected = state.suggestionMealFilter == meal,
                        onClick = { onSelectMealFilter(meal) }
                    )
                }
            }
        }

        // 3. Optional AI Meal Coach Trigger Button
        item(key = "ai_coach_button") {
            Button(
                onClick = onRequestAiSuggestions,
                enabled = !aiState.isLoadingAiSuggestions,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.aiAccent,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_suggest_meals_button")
            ) {
                if (aiState.isLoadingAiSuggestions) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("جاري تجهيز اقتراحات ذكية بالعامية المصرية...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "✨ اقتراح أذكى بالـ AI من أكلاتك",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                }
            }
        }

        // 4. AI Meal Ideas Results (when available)
        if (aiState.aiMealIdeas.isNotEmpty()) {
            item(key = "ai_ideas_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TipsAndUpdates,
                        contentDescription = null,
                        tint = semantic.aiAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "أفكار الكوتش الذكي",
                        style = MaterialTheme.typography.titleMedium,
                        color = semantic.aiAccent
                    )
                }
            }

            items(aiState.aiMealIdeas, key = { it.id }) { idea ->
                AiMealIdeaCard(
                    idea = idea,
                    bigVisualMode = big,
                    onLogClick = { onLogAiMealIdea(idea) },
                    onSpeakClick = {
                        val speech = "اقتراح وجبة: ${idea.title}. إجمالي ${idea.totalKcal} سعر حراري و${idea.totalProtein} جرام بروتين. ${idea.prepTip}"
                        onSpeakText(speech)
                    }
                )
            }
        }

        // 5. Offline Rule-Based Combos Section
        if (combos.isNotEmpty()) {
            item(key = "offline_combos_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "وجبات متكاملة من أكلاتك (بدون إنترنت)",
                        style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "تركيبات بروتين + نشويات متوازنة على قد سعراتك المتبقية",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(combos, key = { it.id }) { combo ->
                OfflineSuggestionCard(
                    suggestion = combo,
                    bigVisualMode = big,
                    onLogClick = { onLogOfflineSuggestion(combo) },
                    onSpeakClick = {
                        val speech = "وجبة مقترحة: ${combo.title}. ${combo.subtitle}. فيها ${combo.totalKcal} سعر حراري و${combo.totalProtein} جرام بروتين"
                        onSpeakText(speech)
                    }
                )
            }
        }

        // 6. Offline Single-Food Suggestions Section
        if (singles.isNotEmpty()) {
            item(key = "offline_singles_header") {
                Text(
                    text = "اختيارات سريعة (صنف واحد)",
                    style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(singles, key = { it.id }) { single ->
                OfflineSuggestionCard(
                    suggestion = single,
                    bigVisualMode = big,
                    onLogClick = { onLogOfflineSuggestion(single) },
                    onSpeakClick = {
                        val speech = "${single.title}، ${single.subtitle}، فيها ${single.totalKcal} سعر حراري"
                        onSpeakText(speech)
                    }
                )
            }
        }

        if (state.offlineSuggestions.isEmpty()) {
            item(key = "no_suggestions") {
                AklatyCard(contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "🥗", fontSize = 40.sp)
                        Text(
                            text = "أضف أكلات في قائمة أكلاتي عشان أقدر أقترح لك وجبات",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun OfflineSuggestionCard(
    suggestion: MealSuggestion,
    bigVisualMode: Boolean,
    onLogClick: () -> Unit,
    onSpeakClick: () -> Unit
) {
    val semantic = LocalAklatyColors.current

    AklatyCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(semantic.tealSoftTint)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = suggestion.items.joinToString(" ") { it.food.emoji },
                    fontSize = if (bigVisualMode) 30.sp else 24.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MealBadge(mealType = suggestion.mealType)
                    if (suggestion.isCombo) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = semantic.emeraldBg
                        ) {
                            Text(
                                text = "وجبة متكاملة",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.emerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = suggestion.title,
                    style = if (bigVisualMode) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = suggestion.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SpeakCircleButton(
                contentDescription = stringResource(R.string.cd_speak_meal),
                onClick = onSpeakClick,
                modifier = Modifier.testTag("speak_suggestion_${suggestion.id}")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${suggestion.totalKcal} سعر",
                        fontSize = if (bigVisualMode) 16.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.proteinBg
                ) {
                    Text(
                        text = "${suggestion.totalProtein} جم بروتين",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.protein,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Button(
                onClick = onLogClick,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.testTag("log_suggestion_${suggestion.id}")
            ) {
                Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("سجّل الوجبة")
            }
        }
    }
}

@Composable
private fun AiMealIdeaCard(
    idea: AiMealIdea,
    bigVisualMode: Boolean,
    onLogClick: () -> Unit,
    onSpeakClick: () -> Unit
) {
    val semantic = LocalAklatyColors.current

    AklatyCard(
        containerColor = semantic.aiAccentBg.copy(alpha = 0.45f),
        borderColor = semantic.aiAccent.copy(alpha = 0.30f),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = semantic.aiAccent
                    ) {
                        Text(
                            text = "✨ اقتراح AI",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    MealBadge(mealType = idea.mealType)
                }

                Text(
                    text = idea.title,
                    style = if (bigVisualMode) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (idea.prepTip.isNotBlank()) {
                    Text(
                        text = idea.prepTip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SpeakCircleButton(
                contentDescription = stringResource(R.string.cd_speak_meal),
                onClick = onSpeakClick,
                containerColor = semantic.aiAccentBg,
                iconTint = semantic.aiAccent
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            idea.items.forEach { item ->
                Text(
                    text = "${item.emoji} ${item.name} — ${item.grams} جم (${item.kcal} سعر)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${idea.totalKcal} سعر • ${idea.totalProtein} جم بروتين",
                style = MaterialTheme.typography.titleSmall,
                color = semantic.aiAccent,
                fontWeight = FontWeight.Bold
            )

            Button(
                onClick = onLogClick,
                colors = ButtonDefaults.buttonColors(containerColor = semantic.aiAccent),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("سجّل الوجبة")
            }
        }
    }
}
