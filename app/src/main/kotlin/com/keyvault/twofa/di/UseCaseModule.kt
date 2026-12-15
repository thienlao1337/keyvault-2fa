package com.keyvault.twofa.di

import com.keyvault.twofa.domain.backup.BackupCodec
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.usecase.AddAccountUseCase
import com.keyvault.twofa.domain.usecase.DeleteAccountUseCase
import com.keyvault.twofa.domain.usecase.ExportBackupUseCase
import com.keyvault.twofa.domain.usecase.ImportBackupUseCase
import com.keyvault.twofa.domain.usecase.ObserveVaultCodesUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import kotlinx.coroutines.CoroutineDispatcher

/** The domain module stays free of DI annotations; use cases are wired here. */
@Module
@InstallIn(ViewModelComponent::class)
object UseCaseModule {
    @Provides
    fun observeVaultCodes(
        repository: AccountRepository,
        clock: EpochClock,
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ) = ObserveVaultCodesUseCase(repository, clock, dispatcher)

    @Provides
    fun addAccount(repository: AccountRepository) = AddAccountUseCase(repository)

    @Provides
    fun deleteAccount(repository: AccountRepository) = DeleteAccountUseCase(repository)

    @Provides
    fun exportBackup(
        repository: AccountRepository,
        codec: BackupCodec,
        clock: EpochClock,
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ) = ExportBackupUseCase(repository, codec, clock, dispatcher)

    @Provides
    fun importBackup(
        repository: AccountRepository,
        codec: BackupCodec,
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ) = ImportBackupUseCase(repository, codec, dispatcher)
}
