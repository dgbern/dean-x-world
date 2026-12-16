package com.deanxworld.domain.usecase

import com.deanxworld.domain.creation.CreationProposal
import com.deanxworld.domain.imagination.ImaginationBudget
import com.deanxworld.domain.imagination.ImaginationMind
import com.deanxworld.domain.imagination.ImaginationPrompt
import com.deanxworld.domain.imagination.ImaginationStore
import com.deanxworld.domain.imagination.MindException
import com.deanxworld.domain.model.OriginSource
import com.deanxworld.domain.model.WorldSnapshot
import kotlinx.coroutines.withTimeout
import java.time.Instant
import java.time.ZoneId

/**
 * Phase 8B: one citizen thought. Never called by the simulation or catch-up: only by the
 * foreground loop (3-5 real minutes apart, online, app visible) or the Settings button. The world
 * lock is held only to read the world and to adopt the idea, never during the network call, so the
 * Prophet's chat is never kept waiting. Failures back off quietly; the people's own local free will
 * carries on regardless.
 */
class ImaginationUseCase(
    private val session: WorldSession,
    private val mind: () -> ImaginationMind?,
    private val store: ImaginationStore,
    private val online: () -> Boolean = { true },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    sealed interface Outcome {
        val note: String
        data class Adopted(val title: String, val snapshot: WorldSnapshot, override val note: String) : Outcome
        data class Dropped(override val note: String) : Outcome
        data class Skipped(override val note: String) : Outcome
        data class Failed(override val note: String) : Outcome
    }

    /** Thought calls made in this process (tests use it to prove none come from ticks or catch-up). */
    @Volatile var calls = 0
        private set

    fun budget(nowMs: Long = session.clock.nowMs()): ImaginationBudget = store.read().forDay(day(nowMs))

    fun setEnabled(on: Boolean) = store.write(budget().copy(enabled = on))
    fun setLimit(n: Int) = store.write(budget().copy(dailyLimit = n.coerceIn(0, ImaginationBudget.MAX_LIMIT)))

    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate().toString()

    private fun endOfDay(ms: Long): Long =
        Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate().plusDays(1).atStartOfDay(zone()).toInstant().toEpochMilli()

    private fun record(b: ImaginationBudget, o: Outcome): Outcome { store.write(b.copy(lastOutcome = o.note)); return o }

    suspend fun think(manual: Boolean = false): Outcome {
        val now = session.clock.nowMs()
        var b = budget(now)
        b.blockedReason(now, manual)?.let { return Outcome.Skipped(it) }
        if (!online()) return Outcome.Skipped("offline")
        val m = mind() ?: return Outcome.Skipped("no Gemini key, or Gemini is switched off")
        val world = session.locked { session.loadOrCreate() }
        // Spend nothing when the people have no room for another idea.
        if (!session.engine.freeWillHasRoom(world)) return record(b, Outcome.Skipped("the people are busy with their own ideas"))
        val muses = ImaginationPrompt.muses(world, now)
        val raw = try {
            calls++
            withTimeout(TIMEOUT_MS) { m.imagine(ImaginationPrompt.SYSTEM, ImaginationPrompt.prompt(world, muses)) }
        } catch (e: MindException) {
            b = when (e.kind) {
                MindException.Kind.QUOTA_DAY -> b.copy(restUntilMs = endOfDay(now))
                MindException.Kind.BUSY -> b.copy(restUntilMs = now + (e.retryMs ?: ImaginationBudget.BUSY_REST_MS).coerceAtLeast(ImaginationBudget.BUSY_REST_MS))
                MindException.Kind.NETWORK -> b.copy(restUntilMs = now + ImaginationBudget.NETWORK_REST_MS)
                MindException.Kind.BAD_REPLY -> b.copy(usedToday = b.usedToday + 1, lastThoughtMs = now)
            }
            return record(b, Outcome.Failed("the mind is resting (${e.kind.name.lowercase().replace('_', ' ')})"))
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            return record(b.copy(restUntilMs = now + ImaginationBudget.NETWORK_REST_MS), Outcome.Failed("the mind is resting (timeout)"))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return record(b.copy(restUntilMs = now + ImaginationBudget.NETWORK_REST_MS), Outcome.Failed("the mind is resting (network)"))
        }
        b = b.copy(usedToday = b.usedToday + 1, lastThoughtMs = now)
        val idea = CreationProposal.fromJson(raw, now, OriginSource.AI_MIND)
            ?: return record(b, Outcome.Dropped("an idea that could not be read was set aside"))
        val withDesigners = idea.copy(designerIds = ImaginationPrompt.designerIds(raw, world, muses))
        return session.locked {
            val current = session.loadOrCreate()
            val a = session.engine.adopt(current, withDesigners)
            val snap = a.snapshot
            if (snap == null) {
                record(b, Outcome.Dropped("\"${idea.title}\" was set aside: ${a.rejected}"))
            } else {
                session.repository.saveSnapshot(snap, a.events)
                record(b, Outcome.Adopted(idea.title, snap, "the people took up \"${idea.title}\""))
            }
        }
    }

    companion object {
        const val TIMEOUT_MS = 25_000L
    }
}
