package com.sixgod.tv

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Rational
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repo: PlaylistRepository
    private lateinit var audioManager: AudioManager

    private var player: ExoPlayer? = null

    private lateinit var playerContainer: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var tvLoadingStatus: TextView
    private lateinit var tvGestureHint: TextView
    private lateinit var hudOverlay: RelativeLayout
    private lateinit var tvNowPlaying: TextView
    private lateinit var tvStreamMeta: TextView
    private lateinit var btnFavorite: TextView
    private lateinit var btnSourceSettings: TextView
    private lateinit var btnPrevChannel: TextView
    private lateinit var btnNextChannel: TextView
    private lateinit var btnSwitchLine: TextView
    private lateinit var btnDrawerChannels: TextView
    private lateinit var btnAspect: TextView
    private lateinit var btnPip: TextView
    private lateinit var btnFullscreen: TextView

    private lateinit var portraitPanel: LinearLayout
    private lateinit var etSearch: EditText
    private lateinit var btnRefresh: TextView
    private lateinit var tvSourceSummary: TextView
    private lateinit var rvGroups: RecyclerView
    private lateinit var rvChannels: RecyclerView

    private lateinit var landscapeDrawer: LinearLayout
    private lateinit var btnCloseDrawer: TextView
    private lateinit var rvDrawerGroups: RecyclerView
    private lateinit var rvDrawerChannels: RecyclerView

    private lateinit var groupAdapter: GroupAdapter
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var drawerGroupAdapter: GroupAdapter
    private lateinit var drawerChannelAdapter: ChannelAdapter

    private var allChannels: List<Channel> = emptyList()
    private var filteredChannels: List<Channel> = emptyList()
    private var selectedGroup: String = "全部"
    private var searchQuery: String = ""
    private var favorites: MutableSet<String> = mutableSetOf()

    private var currentChannel: Channel? = null
    private var currentLineIndex: Int = 0
    private var failedAttemptsForChannel: Int = 0
    private var currentResolutionText: String = ""
    private var aspectModeIndex: Int = 0
    private var isFullscreen: Boolean = false

    private val hideHudRunnable = Runnable {
        hudOverlay.visibility = View.GONE
    }

    private val hideGestureRunnable = Runnable {
        tvGestureHint.visibility = View.GONE
    }

    private val streamWatchdogRunnable = Runnable {
        val ch = currentChannel ?: return@Runnable
        val p = player ?: return@Runnable
        if (p.playbackState != Player.STATE_READY || !p.isPlaying) {
            tryNextLine("线路 ${currentLineIndex + 1} 缓冲超时")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = PlaylistRepository(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        favorites = repo.getFavorites()

        bindViews()
        setupAdapters()
        setupPlayer()
        setupControls()
        setupGestures()
        applyOrientationUi(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)

        // Instant startup from cache, then refresh from GitHub silently
        val cached = repo.loadCached()
        if (cached.isNotEmpty()) {
            allChannels = cached
            tvSourceSummary.text = "已加载本地缓存 (${cached.size} 频道)，正在同步 GitHub..."
            rebuildGroupsAndList()
            autoStartLastOrFirstChannel()
        }
        refreshPlaylist(autoPlayIfIdle = cached.isEmpty())
    }

    private fun bindViews() {
        playerContainer = findViewById(R.id.playerContainer)
        playerView = findViewById(R.id.playerView)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        tvLoadingStatus = findViewById(R.id.tvLoadingStatus)
        tvGestureHint = findViewById(R.id.tvGestureHint)
        hudOverlay = findViewById(R.id.hudOverlay)
        tvNowPlaying = findViewById(R.id.tvNowPlaying)
        tvStreamMeta = findViewById(R.id.tvStreamMeta)
        btnFavorite = findViewById(R.id.btnFavorite)
        btnSourceSettings = findViewById(R.id.btnSourceSettings)
        btnPrevChannel = findViewById(R.id.btnPrevChannel)
        btnNextChannel = findViewById(R.id.btnNextChannel)
        btnSwitchLine = findViewById(R.id.btnSwitchLine)
        btnDrawerChannels = findViewById(R.id.btnDrawerChannels)
        btnAspect = findViewById(R.id.btnAspect)
        btnPip = findViewById(R.id.btnPip)
        btnFullscreen = findViewById(R.id.btnFullscreen)

        portraitPanel = findViewById(R.id.portraitPanel)
        etSearch = findViewById(R.id.etSearch)
        btnRefresh = findViewById(R.id.btnRefresh)
        tvSourceSummary = findViewById(R.id.tvSourceSummary)
        rvGroups = findViewById(R.id.rvGroups)
        rvChannels = findViewById(R.id.rvChannels)

        landscapeDrawer = findViewById(R.id.landscapeDrawer)
        btnCloseDrawer = findViewById(R.id.btnCloseDrawer)
        rvDrawerGroups = findViewById(R.id.rvDrawerGroups)
        rvDrawerChannels = findViewById(R.id.rvDrawerChannels)
    }

    private fun setupAdapters() {
        val onGroupSelect: (String) -> Unit = { group ->
            selectedGroup = group
            rebuildGroupsAndList()
        }
        val onChannelSelect: (Channel) -> Unit = { ch ->
            playChannel(ch, resetPreferred = false)
            landscapeDrawer.visibility = View.GONE
        }
        val onFavToggle: (Channel) -> Unit = { ch ->
            val added = repo.toggleFavorite(ch.id)
            favorites = repo.getFavorites()
            updateFavoriteButton()
            rebuildGroupsAndList()
            Toast.makeText(this, if (added) "已收藏 ${ch.name}" else "已取消收藏 ${ch.name}", Toast.LENGTH_SHORT).show()
        }

        groupAdapter = GroupAdapter(onGroupSelect)
        channelAdapter = ChannelAdapter(onChannelSelect, onFavToggle)
        drawerGroupAdapter = GroupAdapter(onGroupSelect)
        drawerChannelAdapter = ChannelAdapter(onChannelSelect, onFavToggle)

        rvGroups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvGroups.adapter = groupAdapter
        rvChannels.layoutManager = LinearLayoutManager(this)
        rvChannels.adapter = channelAdapter

        rvDrawerGroups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvDrawerGroups.adapter = drawerGroupAdapter
        rvDrawerChannels.layoutManager = LinearLayoutManager(this)
        rvDrawerChannels.adapter = drawerChannelAdapter
    }

    private fun setupPlayer() {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 12; Mobile) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(8_000)
            .setAllowCrossProtocolRedirects(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                2_500,   // min buffer
                18_000,  // max buffer
                1_000,   // playback start buffer (snappy zapping!)
                2_000    // rebuffer
            )
            .build()

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl)
            .build()

        exo.playWhenReady = true
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> {
                        showLoading("正在缓冲 线路 ${currentLineIndex + 1}/${currentChannel?.urls?.size ?: 1}...")
                        restartWatchdog()
                    }
                    Player.STATE_READY -> {
                        cancelWatchdog()
                        hideLoading()
                        failedAttemptsForChannel = 0
                        currentChannel?.let { ch ->
                            val url = ch.urls.getOrNull(currentLineIndex)
                            if (url != null) repo.savePreferredUrl(ch.id, url)
                        }
                        updateMetaLine()
                    }
                    Player.STATE_ENDED -> {
                        tryNextLine("流已结束")
                    }
                    Player.STATE_IDLE -> Unit
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    currentResolutionText = "${videoSize.width}×${videoSize.height}"
                    updateMetaLine()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                cancelWatchdog()
                tryNextLine("线路 ${currentLineIndex + 1} 播放失败")
            }
        })

        player = exo
        playerView.player = exo
    }

    private fun setupControls() {
        btnFavorite.setOnClickListener {
            val ch = currentChannel ?: return@setOnClickListener
            val added = repo.toggleFavorite(ch.id)
            favorites = repo.getFavorites()
            updateFavoriteButton()
            rebuildGroupsAndList()
            Toast.makeText(this, if (added) "已收藏 ${ch.name}" else "已取消收藏 ${ch.name}", Toast.LENGTH_SHORT).show()
            scheduleHudAutoHide()
        }

        btnSourceSettings.setOnClickListener {
            showSourceSettingsDialog()
        }

        btnPrevChannel.setOnClickListener {
            stepChannel(-1)
            scheduleHudAutoHide()
        }

        btnNextChannel.setOnClickListener {
            stepChannel(1)
            scheduleHudAutoHide()
        }

        btnSwitchLine.setOnClickListener {
            val ch = currentChannel ?: return@setOnClickListener
            if (ch.urls.size <= 1) {
                Toast.makeText(this, "当前频道仅 1 条线路", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            failedAttemptsForChannel = 0
            currentLineIndex = (currentLineIndex + 1) % ch.urls.size
            tuneCurrentLine("手动切换至线路 ${currentLineIndex + 1}/${ch.urls.size}")
            scheduleHudAutoHide()
        }

        btnDrawerChannels.setOnClickListener {
            landscapeDrawer.visibility = if (landscapeDrawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            hudOverlay.visibility = View.GONE
        }

        btnCloseDrawer.setOnClickListener {
            landscapeDrawer.visibility = View.GONE
        }

        btnAspect.setOnClickListener {
            aspectModeIndex = (aspectModeIndex + 1) % 3
            when (aspectModeIndex) {
                0 -> {
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    btnAspect.text = "适应"
                }
                1 -> {
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    btnAspect.text = "铺满"
                }
                else -> {
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                    btnAspect.text = "拉伸"
                }
            }
            scheduleHudAutoHide()
        }

        btnPip.setOnClickListener {
            enterPipMode()
        }

        btnFullscreen.setOnClickListener {
            requestedOrientation = if (isFullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }

        btnRefresh.setOnClickListener {
            refreshPlaylist(autoPlayIfIdle = currentChannel == null)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                rebuildGroupsAndList()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        var downY = 0f
        var downX = 0f
        var dragging = false
        var startBrightness = 0.5f
        var startVolume = 5

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (landscapeDrawer.visibility == View.VISIBLE) {
                    landscapeDrawer.visibility = View.GONE
                    return true
                }
                toggleHud()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val p = player ?: return true
                if (p.isPlaying) {
                    p.pause()
                    showGestureHint("⏸ 已暂停")
                } else {
                    p.play()
                    showGestureHint("▶ 继续播放")
                }
                return true
            }
        })

        playerView.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    dragging = false
                    val lp = window.attributes
                    startBrightness = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = downY - event.y
                    val dx = event.x - downX
                    if (!dragging && abs(dy) > 36 && abs(dy) > abs(dx) * 1.4f) {
                        dragging = true
                    }
                    if (dragging && playerContainer.height > 0) {
                        val ratio = dy / (playerContainer.height * 0.75f)
                        if (downX < playerContainer.width / 2f) {
                            val newBright = (startBrightness + ratio).coerceIn(0.05f, 1.0f)
                            val lp = window.attributes
                            lp.screenBrightness = newBright
                            window.attributes = lp
                            showGestureHint("☀ 亮度 ${(newBright * 100).toInt()}%")
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val newVol = (startVolume + ratio * maxVol).toInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                            showGestureHint("🔊 音量 ${(newVol * 100 / maxVol)}%")
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                }
            }
            true
        }
    }

    private fun refreshPlaylist(autoPlayIfIdle: Boolean) {
        tvSourceSummary.text = "正在从 GitHub 拉取 ${repo.selectedPreset.label}..."
        scope.launch {
            val result = repo.fetchFromGitHub()
            if (result.channels.isNotEmpty()) {
                allChannels = result.channels
                tvSourceSummary.text = result.summary
                rebuildGroupsAndList()
                if (autoPlayIfIdle || currentChannel == null) {
                    autoStartLastOrFirstChannel()
                }
            } else {
                tvSourceSummary.text = result.summary
                Toast.makeText(this@MainActivity, result.summary, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun autoStartLastOrFirstChannel() {
        if (allChannels.isEmpty()) return
        val lastId = repo.lastChannelId
        val target = allChannels.firstOrNull { it.id == lastId }
            ?: allChannels.firstOrNull { it.id == "CCTV-1" }
            ?: allChannels.first()
        playChannel(target, resetPreferred = false)
    }

    private fun rebuildGroupsAndList() {
        val dynamicGroups = allChannels.map { it.group }.distinct()
        val adultGroups = dynamicGroups.filter {
            it.startsWith("🔞") || it.contains("成人") || it.equals("XXX", ignoreCase = true)
        }
        val groups = buildList {
            add("全部")
            if (favorites.isNotEmpty()) add("★ 收藏")
            addAll(adultGroups)
            addAll(dynamicGroups.filterNot { it in adultGroups })
        }
        if (selectedGroup !in groups) {
            selectedGroup = "全部"
        }

        filteredChannels = allChannels.filter { ch ->
            val groupMatch = when (selectedGroup) {
                "全部" -> true
                "★ 收藏" -> favorites.contains(ch.id)
                else -> ch.group == selectedGroup
            }
            val searchMatch = if (searchQuery.isBlank()) true
            else ch.name.contains(searchQuery, ignoreCase = true) ||
                ch.group.contains(searchQuery, ignoreCase = true)
            groupMatch && searchMatch
        }

        groupAdapter.submit(groups, selectedGroup)
        drawerGroupAdapter.submit(groups, selectedGroup)
        channelAdapter.submit(filteredChannels, currentChannel?.id, favorites)
        drawerChannelAdapter.submit(filteredChannels, currentChannel?.id, favorites)
    }

    private fun playChannel(channel: Channel, resetPreferred: Boolean) {
        currentChannel = channel
        repo.lastChannelId = channel.id
        currentResolutionText = ""
        failedAttemptsForChannel = 0

        val preferred = if (resetPreferred) null else repo.getPreferredUrl(channel.id)
        val idx = if (preferred != null) channel.urls.indexOf(preferred) else -1
        currentLineIndex = if (idx >= 0) idx else 0

        tvNowPlaying.text = channel.name
        updateFavoriteButton()
        rebuildGroupsAndList()
        tuneCurrentLine("正在连接 ${channel.name} (线路 ${currentLineIndex + 1}/${channel.urls.size})...")
        showHudBriefly()
    }

    private fun tuneCurrentLine(statusMsg: String) {
        val ch = currentChannel ?: return
        val url = ch.urls.getOrNull(currentLineIndex) ?: return
        val exo = player ?: return

        showLoading(statusMsg)
        updateMetaLine()
        restartWatchdog()

        val mediaItem = MediaItem.fromUri(Uri.parse(url))
        exo.setMediaItem(mediaItem)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun tryNextLine(reason: String) {
        val ch = currentChannel ?: return
        failedAttemptsForChannel++
        if (failedAttemptsForChannel >= ch.urls.size) {
            cancelWatchdog()
            hideLoading()
            tvStreamMeta.text = "$reason · 全部 ${ch.urls.size} 条线路均不可用，请换台或刷新源"
            return
        }
        currentLineIndex = (currentLineIndex + 1) % ch.urls.size
        tuneCurrentLine("$reason → 自动切换线路 ${currentLineIndex + 1}/${ch.urls.size}")
    }

    private fun stepChannel(delta: Int) {
        val list = if (filteredChannels.isNotEmpty()) filteredChannels else allChannels
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == currentChannel?.id }
        val nextIdx = if (idx < 0) 0 else (idx + delta + list.size) % list.size
        playChannel(list[nextIdx], resetPreferred = false)
    }

    private fun updateFavoriteButton() {
        val ch = currentChannel
        val isFav = ch != null && favorites.contains(ch.id)
        btnFavorite.text = if (isFav) "★ 已收藏" else "☆ 收藏"
    }

    private fun updateMetaLine() {
        val ch = currentChannel ?: return
        val resPart = if (currentResolutionText.isNotEmpty()) " · $currentResolutionText" else ""
        tvStreamMeta.text = "${ch.group} · 线路 ${currentLineIndex + 1}/${ch.urls.size}$resPart"
        btnSwitchLine.text = "⇄ 线路 ${currentLineIndex + 1}/${ch.urls.size}"
    }

    private fun showSourceSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_sources, null)
        val rg = view.findViewById<RadioGroup>(R.id.rgPresets)
        val etCustom = view.findViewById<EditText>(R.id.etCustomUrl)
        val cbAppend = view.findViewById<CheckBox>(R.id.cbAppendCustom)
        val cbIpv6 = view.findViewById<CheckBox>(R.id.cbFilterIpv6)
        val cbAdult = view.findViewById<CheckBox>(R.id.cbIncludeAdult)

        etCustom.setText(repo.customUrlsText)
        cbAppend.isChecked = repo.appendCustomToPreset
        cbIpv6.isChecked = repo.filterIpv6
        cbAdult.isChecked = repo.includeAdultChannels

        val checkedId = when (repo.selectedPreset) {
            SourcePreset.ALL_IN_ONE -> R.id.rbAllInOne
            SourcePreset.DOMESTIC_IPV4 -> R.id.rbDomestic
            SourcePreset.GLOBAL_COUNTRIES -> R.id.rbGlobal
            SourcePreset.CUSTOM_ONLY -> R.id.rbCustomOnly
            SourcePreset.ADULT_18 -> R.id.rbAdult
        }
        rg.check(checkedId)

        AlertDialog.Builder(this)
            .setView(view)
            .setPositiveButton("保存并刷新") { _, _ ->
                val newPreset = when (rg.checkedRadioButtonId) {
                    R.id.rbDomestic -> SourcePreset.DOMESTIC_IPV4
                    R.id.rbGlobal -> SourcePreset.GLOBAL_COUNTRIES
                    R.id.rbCustomOnly -> SourcePreset.CUSTOM_ONLY
                    R.id.rbAdult -> SourcePreset.ADULT_18
                    else -> SourcePreset.ALL_IN_ONE
                }
                val overlayAdult = cbAdult.isChecked
                val enablingAdult = newPreset == SourcePreset.ADULT_18 || overlayAdult
                val alreadyEnabledAdult =
                    repo.includeAdultChannels || repo.selectedPreset == SourcePreset.ADULT_18

                val persistAndRefresh = {
                    repo.selectedPreset = newPreset
                    repo.customUrlsText = etCustom.text.toString().trim()
                    repo.appendCustomToPreset = cbAppend.isChecked
                    repo.filterIpv6 = cbIpv6.isChecked
                    repo.includeAdultChannels = overlayAdult || newPreset == SourcePreset.ADULT_18
                    refreshPlaylist(autoPlayIfIdle = true)
                }

                if (enablingAdult && !alreadyEnabledAdult) {
                    AlertDialog.Builder(this)
                        .setTitle("成人内容确认（18+）")
                        .setMessage("成人频道仅限年满 18 岁的成年人观看。确认你已年满 18 岁，并继续加载公开成人直播源？")
                        .setPositiveButton("我已满 18 岁") { _, _ -> persistAndRefresh() }
                        .setNegativeButton("取消", null)
                        .show()
                } else {
                    persistAndRefresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            hudOverlay.visibility = View.GONE
            landscapeDrawer.visibility = View.GONE
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        } else {
            Toast.makeText(this, "当前系统不支持画中画", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && player?.isPlaying == true) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            hudOverlay.visibility = View.GONE
            landscapeDrawer.visibility = View.GONE
            portraitPanel.visibility = View.GONE
            playerContainer.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        } else {
            applyOrientationUi(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) return
        applyOrientationUi(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    private fun applyOrientationUi(landscape: Boolean) {
        isFullscreen = landscape
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (landscape) {
            portraitPanel.visibility = View.GONE
            btnDrawerChannels.visibility = View.VISIBLE
            btnFullscreen.text = "⛶ 退出全屏"
            playerContainer.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            portraitPanel.visibility = View.VISIBLE
            landscapeDrawer.visibility = View.GONE
            btnDrawerChannels.visibility = View.GONE
            btnFullscreen.text = "⛶ 全屏"
            val heightPx = (resources.displayMetrics.widthPixels * 9f / 16f).toInt().coerceAtLeast(520)
            playerContainer.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heightPx
            )
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                stepChannel(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                stepChannel(1)
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (landscapeDrawer.visibility == View.VISIBLE) {
                    landscapeDrawer.visibility = View.GONE
                    true
                } else if (isFullscreen) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    true
                } else {
                    super.onKeyDown(keyCode, event)
                }
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun toggleHud() {
        if (hudOverlay.visibility == View.VISIBLE) {
            hudOverlay.visibility = View.GONE
            handler.removeCallbacks(hideHudRunnable)
        } else {
            showHudBriefly()
        }
    }

    private fun showHudBriefly() {
        hudOverlay.visibility = View.VISIBLE
        scheduleHudAutoHide()
    }

    private fun scheduleHudAutoHide() {
        handler.removeCallbacks(hideHudRunnable)
        handler.postDelayed(hideHudRunnable, 4_000)
    }

    private fun showLoading(msg: String) {
        tvLoadingStatus.text = msg
        loadingOverlay.visibility = View.VISIBLE
    }

    private fun hideLoading() {
        loadingOverlay.visibility = View.GONE
    }

    private fun showGestureHint(text: String) {
        tvGestureHint.text = text
        tvGestureHint.visibility = View.VISIBLE
        handler.removeCallbacks(hideGestureRunnable)
        handler.postDelayed(hideGestureRunnable, 1_100)
    }

    private fun restartWatchdog() {
        handler.removeCallbacks(streamWatchdogRunnable)
        handler.postDelayed(streamWatchdogRunnable, 6_500)
    }

    private fun cancelWatchdog() {
        handler.removeCallbacks(streamWatchdogRunnable)
    }

    override fun onStop() {
        super.onStop()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !isInPictureInPictureMode) {
            player?.pause()
        }
    }

    override fun onStart() {
        super.onStart()
        if (currentChannel != null) {
            player?.play()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelWatchdog()
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        scope.cancel()
    }
}
