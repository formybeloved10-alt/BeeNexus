package com.beenexus.design

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Inventory
import androidx.compose.material.icons.rounded.PestControl
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.beenexus.core.models.ModuleId

fun ModuleId.icon(): ImageVector = when (this) {
    ModuleId.AUTO_FARM -> Icons.Rounded.Agriculture
    ModuleId.AUTO_CONVERT -> Icons.Rounded.Sync
    ModuleId.AUTO_COLLECT -> Icons.Rounded.Inventory
    ModuleId.AUTO_QUEST -> Icons.Rounded.Flag
    ModuleId.AUTO_MOB -> Icons.Rounded.PestControl
    ModuleId.AUTO_DIG -> Icons.Rounded.Construction
    ModuleId.AUTO_FLY -> Icons.Rounded.Flight
    ModuleId.AUTO_ITEMS -> Icons.Rounded.Bolt
    ModuleId.AUTO_STICKER -> Icons.Rounded.Collections
    ModuleId.BOSS_HUNTER -> Icons.Rounded.EmojiEvents
}

fun ModuleId.accent(): Color = when (this) {
    ModuleId.AUTO_FARM, ModuleId.AUTO_COLLECT -> NexusColors.Gold
    ModuleId.AUTO_CONVERT, ModuleId.AUTO_FLY, ModuleId.AUTO_DIG -> NexusColors.Blue
    ModuleId.AUTO_MOB, ModuleId.BOSS_HUNTER -> NexusColors.Danger
    else -> NexusColors.Violet
}
