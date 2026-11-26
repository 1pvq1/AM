package com.example.androidmaiden.domain.service

import kotlinx.coroutines.flow.*

/** Scheduling contract for platform notification adapters. */
interface TodoReminderScheduler {
    /** Observes whether the current platform can deliver notifications. */
    val delivery: StateFlow<TodoReminderDelivery>

    /** Refreshes platform permission and notification channel state. */
    fun refreshDelivery()

    /** Prompts for permission or opens the platform notification settings. */
    fun requestDelivery()

    /** Applies an idempotent work change. A null timestamp cancels outstanding work. */
    suspend fun apply(taskId: Long, revision: Long, triggerMillis: Long?)
}

/** Availability of background task reminders. */
enum class TodoReminderDelivery { AVAILABLE, BLOCKED, UNSUPPORTED }

/** Retains saved reminder settings on platforms with no notification adapter. */
object UnsupportedTodoReminderScheduler : TodoReminderScheduler {
    override val delivery: StateFlow<TodoReminderDelivery> = MutableStateFlow(TodoReminderDelivery.UNSUPPORTED)

    /** Notification capability is constant on this platform. */
    override fun refreshDelivery() = Unit

    /** This platform has no notification permission flow. */
    override fun requestDelivery() = Unit

    /** There is no platform work to reconcile. */
    override suspend fun apply(taskId: Long, revision: Long, triggerMillis: Long?) = Unit
}
