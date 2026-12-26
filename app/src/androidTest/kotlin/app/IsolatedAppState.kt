package com.precipite.spectra.app

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import uniffi.spectra_core.SecretClass
import uniffi.spectra_core.SecretStore
import uniffi.spectra_core.SecretStoreException
import uniffi.spectra_core.WalletService
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

/** An [AppState] on a throwaway store with no endpoints, and the bridge it reads core through. */
internal class IsolatedAppState(val bridge: WalletServiceBridge, val app: AppState)

/**
 * Run [test] on the main thread, which owns [AppState], over a store of its
 * own. Every write the state queued is finished before the store is deleted.
 */
internal fun withIsolatedAppState(test: suspend IsolatedAppState.() -> Unit) {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val directory = File(context.cacheDir, "isolated-${UUID.randomUUID()}")
    check(directory.mkdirs())
    try {
        runBlocking(Dispatchers.Main) {
            withTimeout(1.minutes) {
                val service = WalletService(endpoints = emptyList())
                service.setSecretStore(InMemorySecretStore())
                val bridge = WalletServiceBridge(context, File(directory, "state.db").absolutePath, service)
                bridge.ready()
                val app = AppState(context, bridge, servicesEnabled = false)
                try {
                    IsolatedAppState(bridge, app).test()
                    app.stateCommands.awaitPending()
                } finally {
                    app.close()
                }
            }
        }
    } finally {
        directory.deleteRecursively()
    }
}

/** Holds one suspended call until the test answers it. */
internal class SuspensionGate<T> {
    private val called = CompletableDeferred<Unit>()
    private val answer = CompletableDeferred<T>()

    /** The held call: waits for [resume]. */
    suspend fun hold(): T {
        called.complete(Unit)
        return answer.await()
    }

    /** Wait until the call is held. */
    suspend fun reached() = called.await()

    fun resume(value: T) {
        answer.complete(value)
    }
}

/** Secrets kept in memory; the device key is kept as core minted it. */
private class InMemorySecretStore : SecretStore {
    private val values = ConcurrentHashMap<Pair<SecretClass, String>, String>()

    override fun loadSecret(kind: SecretClass, key: String): String =
        values[kind to key] ?: throw SecretStoreException.NotFound()

    override fun saveSecret(kind: SecretClass, key: String, value: String) {
        values[kind to key] = value
    }

    override fun deleteSecret(kind: SecretClass, key: String) {
        values.remove(kind to key)
    }

    override fun wrapDeviceKey(key: ByteArray): ByteArray = key

    override fun unwrapDeviceKey(wrapped: ByteArray): ByteArray = wrapped
}
