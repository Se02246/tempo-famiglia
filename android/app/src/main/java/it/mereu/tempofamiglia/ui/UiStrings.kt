package it.mereu.tempofamiglia.ui

import android.content.Context
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.domain.AppUnlimitedCountingState
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.BlockReason
import it.mereu.tempofamiglia.domain.CategoryUnlimitedCountingState
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceUnlimitedCountingState
import it.mereu.tempofamiglia.domain.HealthErrorKind
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UrlValidationIssue
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.domain.WidgetStrings
import java.time.LocalDate

object UiStrings {

    fun isEnglish(context: Context): Boolean =
        context.resources.configuration.locales.get(0)?.language?.equals("en", ignoreCase = true) == true

    fun usageRoleLabel(context: Context, usageMode: UsageMode, deviceRole: DeviceRole): String = when {
        deviceRole == DeviceRole.PARENT -> context.getString(R.string.role_minor_parent_label)
        usageMode == UsageMode.SELF -> context.getString(R.string.role_self_label)
        else -> context.getString(R.string.role_minor_child_label)
    }

    fun usageRoleShortLabel(context: Context, usageMode: UsageMode, deviceRole: DeviceRole): String = when {
        deviceRole == DeviceRole.PARENT -> context.getString(R.string.role_minor_parent_short)
        usageMode == UsageMode.SELF -> context.getString(R.string.role_self_short)
        else -> context.getString(R.string.role_minor_child_short)
    }

    fun urlValidationError(context: Context, rawUrl: String): String? =
        when (UrlPolicy.validateServerUrlIssue(rawUrl)) {
            null -> null
            UrlValidationIssue.BLANK -> context.getString(R.string.url_err_blank)
            UrlValidationIssue.WHITESPACE -> context.getString(R.string.url_err_whitespace)
            UrlValidationIssue.QUERY -> context.getString(R.string.url_err_query)
            UrlValidationIssue.FRAGMENT -> context.getString(R.string.url_err_fragment)
            UrlValidationIssue.INVALID_URI -> context.getString(R.string.url_err_invalid)
            UrlValidationIssue.CREDENTIALS -> context.getString(R.string.url_err_credentials)
            UrlValidationIssue.MISSING_HOST -> context.getString(R.string.url_err_missing_host)
            UrlValidationIssue.INVALID_PORT -> context.getString(R.string.url_err_invalid_port)
            UrlValidationIssue.HTTP_NOT_LOOPBACK -> context.getString(R.string.url_err_http)
            UrlValidationIssue.UNSUPPORTED_SCHEME -> context.getString(R.string.url_err_scheme)
        }

    fun healthOkMessage(context: Context, app: String?, version: String?): String {
        val cleanApp = app?.trim().orEmpty()
        val cleanVer = version?.trim().orEmpty()
        val verLabel = if (cleanVer.isEmpty()) "" else if (cleanVer.startsWith("v", ignoreCase = true)) cleanVer else "v$cleanVer"
        return when {
            cleanApp.isNotEmpty() && verLabel.isNotEmpty() -> context.getString(R.string.health_ok_app_ver, cleanApp, verLabel)
            cleanApp.isNotEmpty() -> context.getString(R.string.health_ok_app, cleanApp)
            verLabel.isNotEmpty() -> context.getString(R.string.health_ok_ver, verLabel)
            else -> context.getString(R.string.health_ok_generic)
        }
    }

    fun healthErrorMessage(context: Context, httpCode: Int, rawMessage: String = ""): String {
        if (httpCode == -3) return context.getString(R.string.health_err_not_tempo)
        if (httpCode == -4) return context.getString(R.string.health_err_wrong_app, rawMessage.ifBlank { "?" })
        return when (UrlPolicy.classifyHealthError(httpCode, rawMessage)) {
            HealthErrorKind.INVALID_URL -> rawMessage.ifBlank { context.getString(R.string.health_err_invalid_url) }
            HealthErrorKind.SSL -> context.getString(R.string.health_err_ssl)
            HealthErrorKind.TIMEOUT -> context.getString(R.string.health_err_timeout)
            HealthErrorKind.UNKNOWN_HOST -> context.getString(R.string.health_err_unknown_host)
            HealthErrorKind.REFUSED -> context.getString(R.string.health_err_refused)
            HealthErrorKind.UNREACHABLE -> context.getString(R.string.health_err_unreachable)
            HealthErrorKind.NOT_FOUND -> context.getString(R.string.health_err_404)
            HealthErrorKind.SERVER_ERROR -> context.getString(R.string.health_err_5xx, httpCode)
            HealthErrorKind.OTHER -> rawMessage.ifBlank { context.getString(R.string.health_err_other, httpCode) }
        }
    }

    fun authErrorMessage(context: Context, httpCode: Int, serverMessage: String = ""): String = when (httpCode) {
        400 -> serverMessage.ifBlank { context.getString(R.string.auth_err_400) }
        401 -> context.getString(R.string.auth_err_401)
        403 -> context.getString(R.string.auth_err_403)
        410 -> context.getString(R.string.auth_err_410)
        429 -> serverMessage.ifBlank { context.getString(R.string.auth_err_429) }
        -1, 0 -> context.getString(R.string.auth_err_unreachable)
        else -> serverMessage.ifBlank { context.getString(R.string.auth_err_other, httpCode) }
    }

    fun pinLockoutMessage(context: Context, remainingSeconds: Int): String =
        context.getString(R.string.pin_lockout_message, PinLockoutPolicy.formatLockoutDuration(remainingSeconds))

    fun dayShortLabel(context: Context, isoDay: Int): String = when (isoDay) {
        1 -> context.getString(R.string.day_short_1)
        2 -> context.getString(R.string.day_short_2)
        3 -> context.getString(R.string.day_short_3)
        4 -> context.getString(R.string.day_short_4)
        5 -> context.getString(R.string.day_short_5)
        6 -> context.getString(R.string.day_short_6)
        7 -> context.getString(R.string.day_short_7)
        else -> "?"
    }

    fun dayFullLabel(context: Context, isoDay: Int): String = when (isoDay) {
        1 -> context.getString(R.string.day_full_1)
        2 -> context.getString(R.string.day_full_2)
        3 -> context.getString(R.string.day_full_3)
        4 -> context.getString(R.string.day_full_4)
        5 -> context.getString(R.string.day_full_5)
        6 -> context.getString(R.string.day_full_6)
        7 -> context.getString(R.string.day_full_7)
        else -> ""
    }

    fun formatDayLabel(context: Context, dayKey: String, todayKey: String): String {
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull() ?: return dayKey
        val d = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return dayKey
        return when (d) {
            today -> context.getString(R.string.common_today)
            today.minusDays(1) -> context.getString(R.string.common_yesterday)
            else -> "%02d/%02d".format(d.dayOfMonth, d.monthValue)
        }
    }

    fun formatChartDayLabel(context: Context, dayKey: String, todayKey: String): String =
        StatsEngine.formatChartDayLabel(
            dayKey = dayKey,
            todayKey = todayKey,
            todayLabel = context.getString(R.string.common_today),
            yesterdayLabel = context.getString(R.string.common_yesterday)
        )

    fun missingPermissionLabels(context: Context, permissions: PermissionSnapshot): List<String> = buildList {
        if (!permissions.usageStats) add(context.getString(R.string.perm_usage_short))
        if (!permissions.overlay) add(context.getString(R.string.perm_overlay_short))
        if (!permissions.notifications) add(context.getString(R.string.perm_notifications_short))
        if (!permissions.batteryUnrestricted) add(context.getString(R.string.perm_battery_short))
    }

    fun categoryIconLabel(context: Context, iconKey: String): String = when (iconKey) {
        "games" -> context.getString(R.string.cat_icon_games)
        "film" -> context.getString(R.string.cat_icon_film)
        "video" -> context.getString(R.string.cat_icon_video)
        "music" -> context.getString(R.string.cat_icon_music)
        "book" -> context.getString(R.string.cat_icon_book)
        "study" -> context.getString(R.string.cat_icon_study)
        "social" -> context.getString(R.string.cat_icon_social)
        "utility" -> context.getString(R.string.cat_icon_utility)
        else -> context.getString(R.string.cat_icon_other)
    }

    fun blockBadge(context: Context, decision: BlockDecision): String = when (decision.reason) {
        BlockReason.DOWNTIME -> context.getString(R.string.block_badge_downtime)
        BlockReason.GLOBAL_LIMIT -> context.getString(R.string.block_badge_global)
        BlockReason.DEVICE_LIMIT -> context.getString(R.string.block_badge_device)
        BlockReason.CATEGORY_LIMIT -> (decision.categoryName ?: context.getString(R.string.common_category)).uppercase()
        BlockReason.APP_LIMIT -> context.getString(R.string.block_badge_app)
        BlockReason.NONE -> context.getString(R.string.block_badge_pause)
    }

    fun blockTitle(context: Context, decision: BlockDecision): String = when (decision.reason) {
        BlockReason.DOWNTIME -> context.getString(R.string.block_title_downtime)
        BlockReason.GLOBAL_LIMIT -> context.getString(R.string.block_title_global)
        BlockReason.DEVICE_LIMIT -> context.getString(R.string.block_title_device)
        BlockReason.CATEGORY_LIMIT -> context.getString(
            R.string.block_title_category,
            decision.categoryName ?: context.getString(R.string.common_category)
        )
        BlockReason.APP_LIMIT -> context.getString(R.string.block_title_app)
        BlockReason.NONE -> context.getString(R.string.block_title_default)
    }

    fun blockMessage(context: Context, decision: BlockDecision): String = when (decision.reason) {
        BlockReason.DOWNTIME -> {
            val start = LimitEngine.formatMinutesOfDay(decision.downtimeStartMinutes ?: (21 * 60))
            val end = LimitEngine.formatMinutesOfDay(decision.downtimeEndMinutes ?: (7 * 60 + 30))
            context.getString(R.string.block_msg_downtime, start, end)
        }
        BlockReason.GLOBAL_LIMIT -> context.getString(R.string.block_msg_global)
        BlockReason.DEVICE_LIMIT -> context.getString(R.string.block_msg_device)
        BlockReason.CATEGORY_LIMIT -> context.getString(
            R.string.block_msg_category,
            decision.categoryName ?: context.getString(R.string.common_category)
        )
        BlockReason.APP_LIMIT -> context.getString(R.string.block_msg_app)
        BlockReason.NONE -> decision.message
    }

    fun widgetStrings(context: Context): WidgetStrings = WidgetStrings(
        appName = context.getString(R.string.app_name),
        statusConfigure = context.getString(R.string.status_configure),
        configureSummary = context.getString(R.string.widget_configure_summary),
        waitingSetup = context.getString(R.string.widget_waiting_setup),
        statusUnpaired = context.getString(R.string.status_unpaired),
        statusLocal = context.getString(R.string.status_local),
        statusOffline = context.getString(R.string.status_offline),
        statusSynced = context.getString(R.string.status_synced),
        totalSummary = { used, limit -> context.getString(R.string.widget_total_summary, used, limit) },
        deviceSummary = { used, limit -> context.getString(R.string.widget_device_summary, used, limit) },
        finishedLabel = { used, limit -> context.getString(R.string.widget_finished, used, limit) },
        remainingLabel = { rem -> context.getString(R.string.widget_remaining, rem) },
        updatedPrefix = { hm -> context.getString(R.string.widget_updated_prefix, hm) },
        footerOffline = context.getString(R.string.widget_footer_offline),
        footerParent = context.getString(R.string.widget_footer_parent),
        footerLocal = context.getString(R.string.widget_footer_local),
        totalSectionLabel = context.getString(R.string.widget_section_total),
        devicesSectionLabel = context.getString(R.string.widget_section_devices),
        categoriesSectionLabel = context.getString(R.string.widget_section_categories),
        allDevicesNote = context.getString(R.string.widget_all_devices),
        blockedLabel = context.getString(R.string.widget_blocked_short),
        unlimitedShort = context.getString(R.string.common_unlimited),
        thisDeviceLabel = { name -> context.getString(R.string.common_this_suffix, name) },
        totalReachedLabel = context.getString(R.string.today_global_reached),
        deviceFallbackName = context.getString(R.string.widget_device_fallback)
    )

    fun serverGuideBenefits(context: Context): List<String> = listOf(
        context.getString(R.string.server_guide_benefit_1),
        context.getString(R.string.server_guide_benefit_2),
        context.getString(R.string.server_guide_benefit_3),
        context.getString(R.string.server_guide_benefit_4)
    )

    fun knownAppFallbackLabel(context: Context, packageName: String): String = when (packageName) {
        "com.epicgames.fortnite" -> "Fortnite"
        "com.mojang.minecraftpe" -> "Minecraft"
        "com.roblox.client" -> "Roblox"
        "com.google.android.youtube" -> "YouTube"
        "com.netflix.mediaclient" -> "Netflix"
        "com.amazon.avod.thirdpartyclient" -> "Prime Video"
        "com.disney.disneyplus" -> "Disney+"
        "com.instagram.android" -> "Instagram"
        "com.facebook.katana" -> "Facebook"
        "com.instagram.barcelona" -> "Threads"
        "com.zhiliaoapp.musically" -> "TikTok"
        "com.twitter.android" -> "X"
        "com.whatsapp" -> "WhatsApp"
        "com.google.android.calculator",
        "com.sec.android.app.popupcalculator" -> context.getString(R.string.known_app_calculator)
        "com.google.android.dialer",
        "com.samsung.android.dialer" -> context.getString(R.string.known_app_phone)
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging" -> context.getString(R.string.known_app_messages)
        "com.android.settings",
        "com.samsung.android.settings" -> context.getString(R.string.known_app_settings)
        "com.google.android.deskclock",
        "com.sec.android.app.clockpackage" -> context.getString(R.string.known_app_clock)
        "com.google.android.GoogleCamera",
        "com.sec.android.app.camera",
        "com.android.camera2" -> context.getString(R.string.known_app_camera)
        else -> packageName.substringAfterLast('.').replaceFirstChar { c -> c.uppercaseChar() }
    }

    fun deviceUnlimitedSummary(context: Context, state: DeviceUnlimitedCountingState): String =
        context.getString(
            if (state.countsInGlobal) R.string.unlimited_status_counts_total
            else R.string.unlimited_status_exempt_total
        )

    fun categoryUnlimitedSummary(context: Context, state: CategoryUnlimitedCountingState): String =
        context.getString(
            when {
                state.countsInGlobal && state.countsInDevice -> R.string.unlimited_status_cat_counts_both
                !state.countsInGlobal && state.countsInDevice -> R.string.unlimited_status_cat_exempt_total
                state.countsInGlobal && !state.countsInDevice -> R.string.unlimited_status_cat_exempt_device
                else -> R.string.unlimited_status_cat_exempt_both
            }
        )

    fun appUnlimitedSummary(context: Context, state: AppUnlimitedCountingState): String {
        val hasCat = state.assignedCategory != null
        return context.getString(
            when {
                state.isAlwaysFree -> R.string.unlimited_status_app_exempt_all
                !state.countsInGlobal && !state.countsInDevice && (!hasCat || !state.countsInCategory) ->
                    R.string.unlimited_status_app_exempt_all
                state.countsInGlobal && !state.countsInDevice && hasCat && !state.countsInCategory ->
                    R.string.unlimited_status_app_counts_total_exempt_dev_cat
                state.countsInGlobal && hasCat && !state.countsInCategory ->
                    R.string.unlimited_status_app_counts_total_exempt_cat
                state.countsInGlobal && !state.countsInDevice ->
                    R.string.unlimited_status_cat_exempt_device
                !state.countsInGlobal && hasCat && !state.countsInCategory ->
                    R.string.unlimited_status_app_exempt_total_and_cat
                !state.countsInGlobal && !state.countsInDevice ->
                    R.string.unlimited_status_cat_exempt_both
                !state.countsInGlobal ->
                    R.string.unlimited_status_app_exempt_total_counts_cat
                else -> R.string.unlimited_status_app_counts_all
            }
        )
    }
}
