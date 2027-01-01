package com.cupolaos.launcher.ui.views

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.cupolaos.launcher.R
import com.cupolaos.launcher.data.UnitFormatter
import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import com.cupolaos.launcher.ui.DashboardState
import com.cupolaos.launcher.weather.HazardAlert
import java.util.Locale
import kotlin.math.roundToInt

interface DashboardActions {
    fun onDockClick(slotIndex: Int)
    fun onDockLongClick(slotIndex: Int)
    fun onAllAppsClick()
    fun onMuteClick()
    fun onEclipseToggle()
    fun onSettingsClick()
    fun onSpeedometerClick()
    fun onSpeedometerLongClick()
    fun onCarClick()
    fun onFuelBarClick()
    fun onMapsClick()
    fun onHomePinClick()
    fun onHomePinLongClick()
    fun onWorkPinClick()
    fun onWorkPinLongClick()
    fun onMediaPrev()
    fun onMediaPlayPause()
    fun onMediaNext()
    fun onWeatherClick()
}

private class IconButtonViews(
    val container: LinearLayout,
    val icon: ImageView,
    val label: TextView
)

/**
 * Programmatic 3-zone panoramic Cupola Precision dashboard layout with crisp monochrome vector icons.
 * Zero scrolling on primary dashboard, crisp 1dp structural dividers, zero shadows/blurs/gradients.
 * Supports 1280x720, 1024x600, 1920x720 landscape, 720x1280 portrait, and pure #050505 Eclipse mode.
 */
class DashboardView(
    context: Context,
    private val actions: DashboardActions
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private var currentState = DashboardState()
    private var currentPortrait = false
    private var currentEclipse = false

    // Shared custom views
    private val speedometerView = SpeedometerView(context)
    private val carSilhouetteView = CarSilhouetteView(context)
    private val fuelRangeBarView = FuelRangeBarView(context)

    // Dynamic widgets updated on render()
    private var brandIcon: ImageView? = null
    private var gpsDot: TextView? = null
    private var btDot: TextView? = null
    private var netDot: TextView? = null
    private var eclipseBtn: IconButtonViews? = null
    private var settingsBtn: IconButtonViews? = null
    private var appsBtn: IconButtonViews? = null
    private var muteBtn: IconButtonViews? = null
    private val dockButtons = arrayOfNulls<TextView>(4)
    private var mapsBtn: IconButtonViews? = null
    private var homeBtn: IconButtonViews? = null
    private var workBtn: IconButtonViews? = null
    private var albumArtView: ImageView? = null
    private var mediaSourceIcon: ImageView? = null
    private var mediaTitleView: TextView? = null
    private var mediaArtistView: TextView? = null
    private var mediaSourceView: TextView? = null
    private var prevBtn: IconButtonViews? = null
    private var playPauseBtn: IconButtonViews? = null
    private var nextBtn: IconButtonViews? = null
    private var hazardBannerBox: LinearLayout? = null
    private var hazardIconView: ImageView? = null
    private var hazardBannerText: TextView? = null
    private var weatherIconView: ImageView? = null
    private var weatherTempView: TextView? = null
    private var weatherCondView: TextView? = null
    private var weatherAqiView: TextView? = null
    private var eclipseClockView: TextView? = null
    private var bootBannerView: TextView? = null
    private val dividers = mutableListOf<View>()
    private val surfaceContainers = mutableListOf<View>()
    private val bgContainers = mutableListOf<View>()

    init {
        val dm = context.resources.displayMetrics
        currentPortrait = dm.widthPixels < dm.heightPixels
        rebuildLayout(currentPortrait, eclipse = false)
        wireSharedListeners()
    }

    private fun wireSharedListeners() {
        speedometerView.setOnClickListener { actions.onSpeedometerClick() }
        speedometerView.setOnLongClickListener {
            actions.onSpeedometerLongClick()
            true
        }
        carSilhouetteView.setOnClickListener { actions.onCarClick() }
        fuelRangeBarView.setOnClickListener { actions.onFuelBarClick() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (w > 0 && h > 0) {
            val wantPortrait = w < h
            if (wantPortrait != currentPortrait) {
                currentPortrait = wantPortrait
                rebuildLayout(currentPortrait, currentEclipse)
                applyStateToWidgets(currentState)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun render(state: DashboardState) {
        currentState = state
        val wantEclipse = state.themeMode == ThemeMode.ECLIPSE
        if (wantEclipse != currentEclipse) {
            currentEclipse = wantEclipse
            rebuildLayout(currentPortrait, currentEclipse)
        }
        applyStateToWidgets(state)
    }

    fun setAnimationsActive(active: Boolean) {
        carSilhouetteView.setAnimationsActive(active)
    }

    private fun rebuildLayout(portrait: Boolean, eclipse: Boolean) {
        removeAllViews()
        dividers.clear()
        surfaceContainers.clear()
        bgContainers.clear()
        appsBtn = null
        (speedometerView.parent as? android.view.ViewGroup)?.removeView(speedometerView)
        (carSilhouetteView.parent as? android.view.ViewGroup)?.removeView(carSilhouetteView)
        (fuelRangeBarView.parent as? android.view.ViewGroup)?.removeView(fuelRangeBarView)

        val root = when {
            eclipse -> buildEclipseLayout()
            portrait -> buildPortraitLayout()
            else -> buildLandscapeLayout()
        }
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Non-blocking cold-boot welcome banner overlay
        val banner = TextView(context).apply {
            text = "CUPOLA OS"
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.25f
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            visibility = View.GONE
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }
        bootBannerView = banner
        addView(
            banner,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(12)
            }
        )
    }

    private fun buildEclipseLayout(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            bgContainers.add(this)
        }

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        val clk = makeText(32f, bold = true, tnum = true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnLongClickListener { actions.onEclipseToggle(); true }
        }
        eclipseClockView = clk
        topBar.addView(clk, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val exitBtn = makeIconButton(R.drawable.ic_eclipse, "EXIT ECLIPSE", 14.5f, iconDp = 18, vertical = false).apply {
            container.minimumWidth = dp(176)
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setPadding(dp(18), dp(10), dp(18), dp(10))
            container.setOnClickListener { actions.onEclipseToggle() }
        }
        eclipseBtn = exitBtn
        topBar.addView(exitBtn.container, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(ThemeTokens.MIN_TOUCH_DP)))
        root.addView(topBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(makeHDivider())

        root.addView(speedometerView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(makeHDivider())

        val mute = makeIconButton(R.drawable.ic_volume_on, "MUTE", 20f, iconDp = 24, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.PRIMARY_TOUCH_DP)
            container.setOnClickListener { actions.onMuteClick() }
        }
        muteBtn = mute
        root.addView(mute.container, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.PRIMARY_TOUCH_DP)))
        return root
    }

    private fun buildLandscapeLayout(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            bgContainers.add(this)
        }

        // === ZONE 1: LEFT RAIL (14% width) ===
        val leftRail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            surfaceContainers.add(this)
        }

        val statusHeader = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(6))
        }
        val brandRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = ImageView(context).apply {
            setImageResource(R.drawable.ic_cupola_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { actions.onSettingsClick() }
        }
        brandIcon = mark
        brandRow.addView(mark, LinearLayout.LayoutParams(dp(26), dp(26)))

        val statusBadges = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        gpsDot = makeMicroStatus("GPS")
        btDot = makeMicroStatus("BT")
        netDot = makeMicroStatus("NET")
        statusBadges.addView(gpsDot)
        statusBadges.addView(btDot)
        statusBadges.addView(netDot)
        brandRow.addView(statusBadges, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        statusHeader.addView(brandRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // Stacked icon-above-label Eclipse & CFG buttons (zero clipping even at 1024x600!)
        val utilRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val ecl = makeIconButton(R.drawable.ic_eclipse, "ECLIPSE", 9.5f, iconDp = 17, vertical = true).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onEclipseToggle() }
        }
        eclipseBtn = ecl
        val cfg = makeIconButton(R.drawable.ic_settings, "CFG", 9.5f, iconDp = 17, vertical = true).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onSettingsClick() }
        }
        settingsBtn = cfg
        utilRow.addView(ecl.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1.25f).apply { rightMargin = dp(4) })
        utilRow.addView(cfg.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 0.95f))
        statusHeader.addView(utilRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        leftRail.addView(statusHeader, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        leftRail.addView(makeHDivider())

        // 4 customizable dock slots (>= 64dp each)
        val dockCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        for (i in 0 until 4) {
            val btn = makeButton("+", 13f).apply {
                minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(6), dp(4), dp(6), dp(4))
                setOnClickListener { actions.onDockClick(i) }
                setOnLongClickListener { actions.onDockLongClick(i); true }
            }
            dockButtons[i] = btn
            val lp = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
                if (i < 3) bottomMargin = dp(6)
            }
            dockCol.addView(btn, lp)
        }
        leftRail.addView(dockCol, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        leftRail.addView(makeHDivider())

        // Dedicated All Apps drawer button (64dp)
        val apps = makeIconButton(R.drawable.ic_apps, "APPS", 14.5f, iconDp = 20, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onAllAppsClick() }
        }
        appsBtn = apps
        leftRail.addView(apps.container, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.MIN_TOUCH_DP)))
        leftRail.addView(makeHDivider())

        // Oversized bottom-anchored MUTE button (88dp+)
        val mute = makeIconButton(R.drawable.ic_volume_on, "MUTE", 15.5f, iconDp = 22, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.PRIMARY_TOUCH_DP)
            container.setOnClickListener { actions.onMuteClick() }
        }
        muteBtn = mute
        leftRail.addView(mute.container, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.PRIMARY_TOUCH_DP)))

        // === ZONE 2: CENTER DECK (48% width) ===
        val centerDeck = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            bgContainers.add(this)
        }
        centerDeck.addView(speedometerView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.38f))
        centerDeck.addView(makeHDivider())
        centerDeck.addView(carSilhouetteView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.72f))
        centerDeck.addView(makeHDivider())
        centerDeck.addView(fuelRangeBarView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(88)))

        // === ZONE 3: RIGHT COLUMN (38% width) ===
        val rightCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            surfaceContainers.add(this)
        }
        rightCol.addView(buildNavBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        rightCol.addView(makeHDivider())
        rightCol.addView(buildMediaBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        rightCol.addView(makeHDivider())
        rightCol.addView(buildWeatherBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        root.addView(leftRail, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 14f))
        root.addView(makeVDivider())
        root.addView(centerDeck, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 48f))
        root.addView(makeVDivider())
        root.addView(rightCol, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 38f))
        return root
    }

    private fun buildPortraitLayout(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            bgContainers.add(this)
        }

        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            surfaceContainers.add(this)
        }
        val mark = ImageView(context).apply {
            setImageResource(R.drawable.ic_cupola_mark)
            setOnClickListener { actions.onSettingsClick() }
        }
        brandIcon = mark
        topBar.addView(mark, LinearLayout.LayoutParams(dp(32), dp(32)))

        gpsDot = makeMicroStatus("GPS")
        btDot = makeMicroStatus("BT")
        netDot = makeMicroStatus("NET")
        topBar.addView(gpsDot, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(10) })
        topBar.addView(btDot)
        topBar.addView(netDot)

        topBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        val ecl = makeIconButton(R.drawable.ic_eclipse, "ECLIPSE", 11.5f, iconDp = 16, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setPadding(dp(12), 0, dp(12), 0)
            container.setOnClickListener { actions.onEclipseToggle() }
        }
        eclipseBtn = ecl
        val cfg = makeIconButton(R.drawable.ic_settings, "CFG", 11.5f, iconDp = 16, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setPadding(dp(12), 0, dp(12), 0)
            container.setOnClickListener { actions.onSettingsClick() }
        }
        settingsBtn = cfg
        topBar.addView(ecl.container, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(ThemeTokens.MIN_TOUCH_DP)).apply { rightMargin = dp(6) })
        topBar.addView(cfg.container, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(ThemeTokens.MIN_TOUCH_DP)))
        root.addView(topBar, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(makeHDivider())

        root.addView(speedometerView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.35f))
        root.addView(makeHDivider())
        root.addView(carSilhouetteView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.55f))
        root.addView(makeHDivider())
        root.addView(fuelRangeBarView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(84)))
        root.addView(makeHDivider())

        root.addView(buildNavBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(makeHDivider())
        root.addView(buildMediaBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(makeHDivider())
        root.addView(buildWeatherBlock(), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(makeHDivider())

        val bottomDock = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            surfaceContainers.add(this)
        }
        for (i in 0 until 4) {
            val btn = makeButton("+", 12.5f).apply {
                minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setOnClickListener { actions.onDockClick(i) }
                setOnLongClickListener { actions.onDockLongClick(i); true }
            }
            dockButtons[i] = btn
            bottomDock.addView(btn, LinearLayout.LayoutParams(0, dp(ThemeTokens.PRIMARY_TOUCH_DP), 1f).apply { rightMargin = dp(6) })
        }
        val apps = makeIconButton(R.drawable.ic_apps, "APPS", 12.5f, iconDp = 18, vertical = true).apply {
            container.minimumHeight = dp(ThemeTokens.PRIMARY_TOUCH_DP)
            container.setOnClickListener { actions.onAllAppsClick() }
        }
        appsBtn = apps
        bottomDock.addView(apps.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.PRIMARY_TOUCH_DP), 1.1f).apply { rightMargin = dp(6) })
        val mute = makeIconButton(R.drawable.ic_volume_on, "MUTE", 14f, iconDp = 20, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.PRIMARY_TOUCH_DP)
            container.setOnClickListener { actions.onMuteClick() }
        }
        muteBtn = mute
        bottomDock.addView(mute.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.PRIMARY_TOUCH_DP), 1.45f))
        root.addView(bottomDock, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return root
    }

    private fun buildNavBlock(): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            surfaceContainers.add(this)
        }
        val maps = makeIconButton(R.drawable.ic_map, "MAPS", 18f, iconDp = 22, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.PRIMARY_TOUCH_DP)
            container.setOnClickListener { actions.onMapsClick() }
        }
        mapsBtn = maps
        box.addView(maps.container, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.PRIMARY_TOUCH_DP)).apply {
            bottomMargin = dp(8)
        })

        val pinRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val home = makeIconButton(R.drawable.ic_home_pin, "HOME", 13.5f, iconDp = 18, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onHomePinClick() }
            container.setOnLongClickListener { actions.onHomePinLongClick(); true }
        }
        val work = makeIconButton(R.drawable.ic_work_pin, "WORK", 13.5f, iconDp = 18, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onWorkPinClick() }
            container.setOnLongClickListener { actions.onWorkPinLongClick(); true }
        }
        homeBtn = home
        workBtn = work
        pinRow.addView(home.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f).apply { rightMargin = dp(8) })
        pinRow.addView(work.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f))
        box.addView(pinRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun buildMediaBlock(): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            surfaceContainers.add(this)
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val art = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        albumArtView = art
        topRow.addView(art, LinearLayout.LayoutParams(dp(80), dp(80)).apply { rightMargin = dp(12) })

        val metaCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val srcRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val srcIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_music_note)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        mediaSourceIcon = srcIcon
        val src = makeText(11f, bold = true, tnum = false).apply {
            letterSpacing = 0.12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        srcRow.addView(srcIcon, LinearLayout.LayoutParams(dp(13), dp(13)).apply { rightMargin = dp(5) })
        srcRow.addView(src, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val title = makeText(18f, bold = true, tnum = false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val artist = makeText(14f, bold = false, tnum = false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaSourceView = src
        mediaTitleView = title
        mediaArtistView = artist
        metaCol.addView(srcRow)
        metaCol.addView(title, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        metaCol.addView(artist, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        topRow.addView(metaCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        box.addView(topRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val controlsRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val prev = makeIconButton(R.drawable.ic_prev, "PREV", 12.5f, iconDp = 16, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onMediaPrev() }
        }
        val play = makeIconButton(R.drawable.ic_play, "PLAY", 13.5f, iconDp = 18, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onMediaPlayPause() }
        }
        val next = makeIconButton(R.drawable.ic_next, "NEXT", 12.5f, iconDp = 16, vertical = false).apply {
            container.minimumHeight = dp(ThemeTokens.MIN_TOUCH_DP)
            container.setOnClickListener { actions.onMediaNext() }
        }
        prevBtn = prev
        playPauseBtn = play
        nextBtn = next
        controlsRow.addView(prev.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f).apply { rightMargin = dp(8) })
        controlsRow.addView(play.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1.3f).apply { rightMargin = dp(8) })
        controlsRow.addView(next.container, LinearLayout.LayoutParams(0, dp(ThemeTokens.MIN_TOUCH_DP), 1f))
        box.addView(controlsRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun buildWeatherBlock(): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { actions.onWeatherClick() }
            surfaceContainers.add(this)
        }

        val hazardBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }
        val hIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_hazard)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val hText = TextView(context).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            letterSpacing = 0.08f
        }
        hazardIconView = hIcon
        hazardBannerText = hText
        hazardBox.addView(hIcon, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(6) })
        hazardBox.addView(hText)
        hazardBannerBox = hazardBox
        box.addView(hazardBox, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val wIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        weatherIconView = wIcon
        val temp = makeText(26f, bold = true, tnum = true)
        val cond = makeText(12.5f, bold = true, tnum = true).apply {
            letterSpacing = 0.06f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val aqi = makeText(12.5f, bold = true, tnum = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        weatherTempView = temp
        weatherCondView = cond
        weatherAqiView = aqi

        row.addView(wIcon, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        row.addView(temp, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(10) })
        row.addView(cond, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        row.addView(aqi, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        box.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun applyStateToWidgets(state: DashboardState) {
        val p = ThemeTokens.paletteFor(state.themeMode)
        setBackgroundColor(p.bg)
        for (v in bgContainers) v.setBackgroundColor(p.bg)
        for (v in surfaceContainers) v.setBackgroundColor(p.surface)
        for (v in dividers) v.setBackgroundColor(p.divider)

        speedometerView.updateState(state)
        carSilhouetteView.updateState(state)
        fuelRangeBarView.updateState(state)

        bootBannerView?.let { b ->
            b.visibility = if (state.bootBannerVisible) View.VISIBLE else View.GONE
            b.background = makeBoxDrawable(p.surface, p.accentAmber)
            b.setTextColor(p.textPrimary)
        }

        eclipseClockView?.let {
            it.text = "${state.clockText}   ${state.dateText}"
            it.setTextColor(p.textPrimary)
        }

        brandIcon?.setColorFilter(p.textPrimary)

        gpsDot?.setTextColor(if (state.hasGpsFix) p.goodGreen else p.accentAmber)
        btDot?.setTextColor(if (state.btConnected) p.goodGreen else p.textMuted)
        netDot?.setTextColor(if (state.networkOnline) p.goodGreen else p.textMuted)

        eclipseBtn?.let { btn ->
            val fg = if (state.themeMode == ThemeMode.ECLIPSE) p.textPrimary else p.accentAmber
            btn.label.text = if (state.themeMode == ThemeMode.ECLIPSE) "EXIT ECLIPSE" else "ECLIPSE"
            btn.label.setTextColor(fg)
            btn.icon.setColorFilter(fg)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }
        settingsBtn?.let { btn ->
            btn.label.setTextColor(p.textPrimary)
            btn.icon.setColorFilter(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }

        for (i in 0 until 4) {
            val btn = dockButtons[i] ?: continue
            val slot = state.dockSlots.getOrNull(i)
            val bound = !slot?.packageName.isNullOrBlank()
            btn.text = if (bound) slot!!.label.uppercase(Locale.US) else "+"
            btn.setTextColor(if (bound) p.textPrimary else p.textMuted)
            btn.background = makeBoxDrawable(if (bound) p.surfaceAlt else p.bg, p.divider)
        }

        appsBtn?.let { btn ->
            btn.icon.setColorFilter(p.accentAmber)
            btn.label.setTextColor(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.surfaceAlt, p.divider)
        }

        muteBtn?.let { btn ->
            if (state.isMuted) {
                btn.icon.setImageResource(R.drawable.ic_volume_mute)
                btn.icon.setColorFilter(0xFFFFFFFF.toInt())
                btn.label.text = "MUTED"
                btn.label.setTextColor(0xFFFFFFFF.toInt())
                btn.container.background = makeBoxDrawable(p.alertRed, p.alertRed)
            } else {
                btn.icon.setImageResource(R.drawable.ic_volume_on)
                btn.icon.setColorFilter(p.textPrimary)
                btn.label.text = "MUTE"
                btn.label.setTextColor(p.textPrimary)
                btn.container.background = makeBoxDrawable(p.surfaceAlt, p.divider)
            }
        }

        mapsBtn?.let { btn ->
            btn.icon.setColorFilter(p.accentAmber)
            btn.label.setTextColor(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.surfaceAlt, p.accentAmber)
        }
        homeBtn?.let { btn ->
            val fg = if (state.hasHomePin) p.textPrimary else p.textMuted
            btn.label.text = if (state.hasHomePin) "HOME" else "HOME +"
            btn.label.setTextColor(fg)
            btn.icon.setColorFilter(fg)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }
        workBtn?.let { btn ->
            val fg = if (state.hasWorkPin) p.textPrimary else p.textMuted
            btn.label.text = if (state.hasWorkPin) "WORK" else "WORK +"
            btn.label.setTextColor(fg)
            btn.icon.setColorFilter(fg)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }

        albumArtView?.let { iv ->
            iv.background = makeBoxDrawable(p.bg, p.divider)
            val art = state.mediaAlbumArt
            if (art != null && !art.isRecycled) {
                iv.setPadding(dp(1), dp(1), dp(1), dp(1))
                iv.clearColorFilter()
                iv.setImageBitmap(art)
            } else {
                iv.setPadding(dp(20), dp(20), dp(20), dp(20))
                iv.setImageResource(R.drawable.ic_music_note)
                iv.setColorFilter(p.textMuted)
            }
        }
        mediaSourceIcon?.setColorFilter(p.accentAmber)
        mediaSourceView?.let {
            it.text = state.mediaSource ?: "MEDIA"
            it.setTextColor(p.textMuted)
        }
        mediaTitleView?.let {
            it.text = state.mediaTitle ?: "NO MEDIA"
            it.setTextColor(if (state.mediaTitle != null) p.textPrimary else p.textMuted)
        }
        mediaArtistView?.let {
            it.text = state.mediaArtist ?: "--"
            it.setTextColor(p.textMuted)
        }
        prevBtn?.let { btn ->
            btn.icon.setColorFilter(p.textPrimary)
            btn.label.setTextColor(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }
        playPauseBtn?.let { btn ->
            btn.icon.setImageResource(if (state.mediaIsPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            btn.icon.setColorFilter(if (state.mediaIsPlaying) p.accentAmber else p.textPrimary)
            btn.label.text = if (state.mediaIsPlaying) "PAUSE" else "PLAY"
            btn.label.setTextColor(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.surfaceAlt, if (state.mediaIsPlaying) p.accentAmber else p.divider)
        }
        nextBtn?.let { btn ->
            btn.icon.setColorFilter(p.textPrimary)
            btn.label.setTextColor(p.textPrimary)
            btn.container.background = makeBoxDrawable(p.bg, p.divider)
        }

        val w = state.weather
        hazardBannerBox?.let { banner ->
            if (w != null && w.hazard != HazardAlert.NONE) {
                banner.visibility = View.VISIBLE
                hazardBannerText?.text = w.hazard.bannerText
                val bg = if (w.hazard.isSevere) p.alertRed else p.accentAmber
                banner.setBackgroundColor(bg)
                hazardBannerText?.setTextColor(0xFFFFFFFF.toInt())
                hazardIconView?.setColorFilter(0xFFFFFFFF.toInt())
            } else {
                banner.visibility = View.GONE
            }
        }

        weatherIconView?.let { iv ->
            val iconRes = weatherIconForCode(w?.weatherCode)
            iv.setImageResource(iconRes)
            val tint = when {
                w == null -> p.textMuted
                w.hazard.isSevere -> p.alertRed
                w.hazard != HazardAlert.NONE -> p.accentAmber
                w.weatherCode == 0 -> p.accentAmber
                else -> p.textPrimary
            }
            iv.setColorFilter(tint)
        }

        val u = state.unitSystem
        weatherTempView?.let {
            it.text = if (w != null) {
                "${UnitFormatter.celsiusToDisplay(w.temperatureC, u)}${UnitFormatter.tempUnit(u)}"
            } else {
                "--°"
            }
            it.setTextColor(if (w != null) p.textPrimary else p.textMuted)
        }
        weatherCondView?.let {
            it.text = if (w != null) {
                val windDisp = UnitFormatter.kmhToDisplay(w.windKmh.toFloat(), u)
                String.format(Locale.US, "%s\nWIND %.0f %s", w.conditionLabel, windDisp, UnitFormatter.speedUnit(u))
            } else {
                "OFFLINE"
            }
            it.setTextColor(if (w != null) p.textPrimary else p.textMuted)
        }
        weatherAqiView?.let {
            if (w?.usAqi != null) {
                val aqiColor = when {
                    w.usAqi <= 50 -> p.goodGreen
                    w.usAqi <= 150 -> p.accentAmber
                    else -> p.alertRed
                }
                it.text = "AQI ${w.usAqi}\n${w.aqiCategory()}"
                it.setTextColor(aqiColor)
                it.background = makeBoxDrawable(p.bg, aqiColor)
            } else {
                it.text = "AQI --"
                it.setTextColor(p.textMuted)
                it.background = makeBoxDrawable(p.bg, p.divider)
            }
        }
    }

    private fun weatherIconForCode(wmoCode: Int?): Int = when (wmoCode) {
        null -> R.drawable.ic_weather_offline
        0 -> R.drawable.ic_weather_clear
        1, 2, 3 -> R.drawable.ic_weather_cloudy
        45, 48 -> R.drawable.ic_weather_fog
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.ic_weather_rain
        71, 73, 75, 77, 85, 86 -> R.drawable.ic_weather_snow
        95, 96, 99 -> R.drawable.ic_weather_storm
        else -> R.drawable.ic_weather_cloudy
    }

    private fun makeIconButton(
        iconRes: Int,
        labelText: String,
        sizeDp: Float,
        iconDp: Int,
        vertical: Boolean
    ): IconButtonViews {
        val box = LinearLayout(context).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            elevation = 0f
            stateListAnimator = null
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val iv = ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val tv = TextView(context).apply {
            text = labelText
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp)
            fontFeatureSettings = ThemeTokens.TNUM_FEATURE
            letterSpacing = 0.08f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val iconLp = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)).apply {
            if (vertical) bottomMargin = dp(4) else rightMargin = dp(6)
        }
        box.addView(iv, iconLp)
        box.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        return IconButtonViews(box, iv, tv)
    }

    private fun makeBoxDrawable(fillColor: Int, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            setStroke(dp(1), strokeColor)
            cornerRadius = dp(2).toFloat()
        }
    }

    private fun makeMicroStatus(label: String): TextView = TextView(context).apply {
        text = label
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
        letterSpacing = 0.06f
        setPadding(dp(4), 0, dp(4), 0)
    }

    private fun makeText(sizeDp: Float, bold: Boolean, tnum: Boolean): TextView = TextView(context).apply {
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.SANS_SERIF
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp)
        if (tnum) fontFeatureSettings = ThemeTokens.TNUM_FEATURE
    }

    private fun makeButton(label: String, sizeDp: Float): TextView = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp)
        fontFeatureSettings = ThemeTokens.TNUM_FEATURE
        letterSpacing = 0.08f
        isClickable = true
        isFocusable = true
        elevation = 0f
        stateListAnimator = null
    }

    private fun makeHDivider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(ThemeTokens.DIVIDER_DP))
        dividers.add(this)
    }

    private fun makeVDivider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ThemeTokens.DIVIDER_DP), LayoutParams.MATCH_PARENT)
        dividers.add(this)
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
