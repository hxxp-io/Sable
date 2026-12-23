package com.hxxp.sable.data.repository

/**
 * Runs a block of writes as ONE database transaction, so an observer never sees half of a multi-row
 * change (e.g. a period's new dates without the flow cleanup that goes with them), and a failure part
 * way through leaves nothing changed.
 *
 * Production wraps Room's `withTransaction` (see SableApplication); [NONE] runs the block as-is for
 * unit tests whose fake DAOs have no database to transact against.
 */
interface TransactionRunner {
    suspend fun <R> run(block: suspend () -> R): R

    companion object {
        val NONE: TransactionRunner = object : TransactionRunner {
            override suspend fun <R> run(block: suspend () -> R): R = block()
        }
    }
}
