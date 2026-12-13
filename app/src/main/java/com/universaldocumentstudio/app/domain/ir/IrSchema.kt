package com.universaldocumentstudio.app.domain.ir

/**
 * Version of the Universal Document IR wire schema.
 *
 * Increment this when a change cannot be read by existing decoders. Each increment must ship an
 * [SchemaMigration] that upgrades the previous version, and a round-trip test that proves it.
 */
const val IR_SCHEMA_VERSION: Int = 1
