// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.core

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.genai.llminference.GraphOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * On-device Gemma via the MediaPipe LLM Inference API (`com.google.mediapipe:tasks-genai`). This is
 * the ONLY co-pilot backend, no cloud, no API key, no network at inference time: the model weights
 * ([GemmaModelManager]) are loaded from local storage and every question is answered on-device.
 *
 * Gemma 3n is multimodal, so the same engine serves both the text co-pilot ([ask]) and the camera
 * "what do you see" vision path ([askWithImage]) — the latter needs [LlmInferenceOptions.setMaxNumImages]
 * (> 0) on the engine plus a per-request session with vision modality enabled.
 *
 * [initialize] is heavy (loads a multi-GB model) and blocking; call it off the main thread. Each
 * request runs in its own [LlmInferenceSession] so conversations don't accumulate state across
 * unrelated questions.
 */
object GemmaEngine {
    // The action set the co-pilot can trigger. Deliberately NON-flight-path-critical (no takeoff,
    // land, or movement via voice) except RETURN_HOME, the one safe "get out of trouble" command.
    // Camera/gimbal/zoom + light are all reversible and safe to hand to the model. This is prompt-
    // engineered tool use: the model emits a bare "ACTION: <NAME>" line and [parseAction] reads it.
    enum class DroneAction {
        RETURN_HOME, TAKE_PHOTO, TOGGLE_RECORD, TOGGLE_LANDING_LIGHT,
        ZOOM_IN, ZOOM_OUT, CENTER_GIMBAL, STATUS_REPORT,
    }

    data class Result(val text: String, val action: DroneAction?)

    private var engine: LlmInference? = null
    @Volatile private var loadedPath: String? = null

    val isReady: Boolean get() = engine != null

    /** Loads the model at [modelPath] into a MediaPipe engine. Idempotent for the same path;
     *  re-initialises if the path changed. Heavy + blocking — run on [Dispatchers.IO]. */
    fun initialize(ctx: Context, modelPath: String) {
        if (engine != null && loadedPath == modelPath) return
        close()
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(1024)
            .setMaxTopK(40)
            .setMaxNumImages(1)   // enables the vision path; text-only requests just ignore it
            .build()
        engine = LlmInference.createFromOptions(ctx, options)
        loadedPath = modelPath
    }

    /** Text co-pilot: question + live flight context → answer or a parsed [DroneAction]. */
    suspend fun ask(question: String, flightContext: String): Result = withContext(Dispatchers.IO) {
        val eng = engine ?: error("Gemma engine not initialised")
        val text = LlmInferenceSession.createFromOptions(eng, textSessionOptions()).use { session ->
            session.addQueryChunk(buildPrompt(question, flightContext, vision = false))
            session.generateResponse()
        }.trim()
        Result(text, parseAction(text))
    }

    /** Vision co-pilot: same contract, plus a live camera frame the model can actually see. */
    suspend fun askWithImage(question: String, flightContext: String, frame: Bitmap): Result =
        withContext(Dispatchers.IO) {
            val eng = engine ?: error("Gemma engine not initialised")
            val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                .setTopK(40)
                .setTemperature(0.6f)
                .setGraphOptions(GraphOptions.builder().setEnableVisionModality(true).build())
                .build()
            val text = LlmInferenceSession.createFromOptions(eng, sessionOptions).use { session ->
                session.addQueryChunk(buildPrompt(question, flightContext, vision = true))
                session.addImage(BitmapImageBuilder(frame).build())
                session.generateResponse()
            }.trim()
            Result(text, parseAction(text))
        }

    fun close() {
        engine?.close()
        engine = null
        loadedPath = null
    }

    private fun textSessionOptions() =
        LlmInferenceSession.LlmInferenceSessionOptions.builder()
            .setTopK(40)
            .setTemperature(0.6f)
            .build()

    // Same system prompt + action contract the co-pilot has always used, so behaviour is unchanged
    // apart from the model now being local Gemma. The vision variant adds a single line telling the
    // model it's looking at a live camera frame.
    private fun buildPrompt(question: String, flightContext: String, vision: Boolean): String = buildString {
        appendLine("You are GlassFalcon's on-device flight co-pilot for a DJI Mavic 2. You have intimate, live awareness of the aircraft's condition AND the current weather (wind, gusts, temperature, precipitation, cloud, visibility, conditions). Be concise, warm, and safety-first, one or two short sentences. If the aircraft is in a risky state (low battery, high wind or gusts near/over the ~10.7m/s rating, precipitation, poor visibility, storms, obstacle, weak GPS), proactively say so and, when the weather is marginal, recommend landing or holding. Reason about the weather like a pilot: gusts matter more than sustained wind, cold drains the battery faster, and rain/fog is a no-fly.")
        if (vision) appendLine("You are also looking at a live frame from the aircraft's downward/forward camera. Answer from what you actually see, and call out anything a pilot should know about: people, vehicles, animals, water, wires, obstacles, or a clear landing spot.")
        appendLine("Live aircraft state: $flightContext")
        appendLine("If the pilot's request clearly maps to one of these actions, reply with ONLY the single line 'ACTION: <NAME>', using exactly one of: RETURN_HOME, TAKE_PHOTO, TOGGLE_RECORD, TOGGLE_LANDING_LIGHT, ZOOM_IN, ZOOM_OUT, CENTER_GIMBAL, STATUS_REPORT. Use STATUS_REPORT when the pilot asks for a status, report, read-out, or 'how are we doing'. Otherwise just answer conversationally.")
        appendLine("Pilot: $question")
    }

    private fun parseAction(text: String): DroneAction? =
        text.takeIf { it.startsWith("ACTION:") }
            ?.let { runCatching { DroneAction.valueOf(it.removePrefix("ACTION:").trim()) }.getOrNull() }
}
