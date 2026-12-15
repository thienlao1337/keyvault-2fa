package com.keyvault.twofa.di

import android.os.SystemClock
import com.keyvault.twofa.domain.backup.BackupCodec
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.security.ElapsedClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    fun epochClock(): EpochClock = EpochClock.Default

    /** Monotonic: immune to the user changing the wall clock to dodge the auto-lock. */
    @Provides
    fun elapsedClock(): ElapsedClock = ElapsedClock { SystemClock.elapsedRealtime() }

    @Provides
    @Singleton
    fun backupCodec(): BackupCodec = BackupCodec()
}
