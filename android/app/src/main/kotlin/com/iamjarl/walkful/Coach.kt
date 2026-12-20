package com.iamjarl.walkful

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.iamjarl.walkful.core.IntervalWalk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/**
 * The interval-walking coach (Pro), as on iOS (Walkful/Features/Coach): one walk at a time for the
 * whole app, so the screen, the notification and the service all see the same one.
 *
 * It ticks while the walk runs and vibrates at each change of pace. With the phone locked in a
 * pocket, [CoachService] keeps the app running as a health foreground service, which needs the
 * physical activity permission. Without that permission the coach still keeps time while the app
 * is open and catches up when it is opened again, and the screen says why the pocket stays quiet.
 */
object Coach {
    private val state = MutableStateFlow(IntervalWalk())
    val walk: StateFlow<IntervalWalk> = state.asStateFlow()

    /** True when the walk runs without the service, so a locked phone feels no cues. */
    private val pocketQuiet = MutableStateFlow(false)
    val cuesUnavailable: StateFlow<Boolean> = pocketQuiet.asStateFlow()

    /** Set by the coach screen while it is on screen, so the end of a walk isn't also a notification. */
    @Volatile var onScreen = false

    // The ticks and their vibrations run off the main thread, so a screen that is slow to draw
    // can't hold a cue back. Every change to the walk is an atomic update of the state.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Started and cancelled on the main thread only: by the screen and by the service's actions. */
    private var ticking: Job? = null

    private fun now() = SystemClock.elapsedRealtime()

    fun setRounds(count: Int) {
        state.update { it.withRounds(count) }
    }

    /** Starts a walk. [phaseSeconds] is shorter only for checking the coach in a debug build. */
    fun start(context: Context, phaseSeconds: Int = IntervalWalk.PHASE_SECONDS) {
        val app = context.applicationContext
        state.update { it.copy(easySeconds = phaseSeconds, briskSeconds = phaseSeconds).start(now()) }
        CoachService.clearFinished(app)
        Haptics.tap(app)
        runTicks(app)
        pocketQuiet.value = !canRunInPocket(app)
        if (!pocketQuiet.value) CoachService.start(app)
    }

    fun togglePause(context: Context) {
        val walk = state.updateAndGet { it.togglePause(now()) }
        if (walk.isRunning) runTicks(context.applicationContext) else ticking?.cancel()
    }

    /** Ends the walk early: back to the plan. */
    fun stop() {
        ticking?.cancel()
        state.update { it.stop() }
    }

    /** After the finished screen: ready for the next walk, with the same number of rounds. */
    fun done(context: Context) {
        CoachService.clearFinished(context.applicationContext)
        ticking?.cancel()
        state.update { it.stop() }
    }

    /**
     * Called when the coach comes back on screen: time spent away is caught up at once, and a walk
     * that started without the physical activity permission gets the service if it was just allowed.
     */
    fun catchUp(context: Context) {
        val app = context.applicationContext
        if (state.value.isRunning) tick(app)
        val walk = state.value
        if (walk.hasStarted && !walk.isFinished && pocketQuiet.value && canRunInPocket(app)) {
            pocketQuiet.value = false
            CoachService.start(app)
        }
    }

    /** The service could not start: keep the walk, say why the pocket is quiet. */
    fun serviceUnavailable() {
        pocketQuiet.value = true
    }

    fun canRunInPocket(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    private fun runTicks(app: Context) {
        ticking?.cancel()
        ticking = scope.launch {
            while (state.value.isRunning) {
                delay(state.value.millisToNextSecond(now()))
                tick(app)
            }
        }
    }

    private fun tick(app: Context) {
        var cue: IntervalWalk.Cue? = null
        // update may run the block again if the walk changed meanwhile; the cue is from the last run.
        state.update { walk -> walk.tick(now()).also { cue = it.cue }.walk }
        cue?.let { Haptics.cue(app, it) }
    }
}

/**
 * Vibrations for the coach. A change of pace has its own pattern, so it can be told apart in a
 * pocket: three short for brisk, one long for easy, and a longer run at the end. They use the alarm
 * usage, as a timer the walker started does, so silent mode and battery saver don't swallow them.
 */
private object Haptics {
    private val alarm = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
    private val touch = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)

    fun tap(context: Context) = vibrate(context, VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK), touch)

    fun cue(context: Context, cue: IntervalWalk.Cue) {
        val pattern = when (cue) {
            IntervalWalk.Cue.BRISK -> longArrayOf(0, 160, 120, 160, 120, 160)
            IntervalWalk.Cue.EASY -> longArrayOf(0, 450)
            IntervalWalk.Cue.FINISHED -> longArrayOf(0, 200, 150, 200, 150, 600)
        }
        vibrate(context, VibrationEffect.createWaveform(pattern, -1), alarm)
    }

    private fun vibrate(context: Context, effect: VibrationEffect, attributes: VibrationAttributes) {
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        if (vibrator.hasVibrator()) vibrator.vibrate(effect, attributes)
    }
}
