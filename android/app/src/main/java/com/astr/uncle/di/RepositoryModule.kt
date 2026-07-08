package com.astr.uncle.di

import com.astr.uncle.data.repository.AuthRepositoryImpl
import com.astr.uncle.data.repository.BufferRepositoryImpl
import com.astr.uncle.data.repository.EvidenceRepositoryImpl
import com.astr.uncle.data.repository.FrameUploadRepositoryImpl
import com.astr.uncle.domain.repository.AuthRepository
import com.astr.uncle.domain.repository.BufferRepository
import com.astr.uncle.domain.repository.EvidenceRepository
import com.astr.uncle.domain.repository.FrameUploadRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    abstract fun bindBufferRepository(impl: BufferRepositoryImpl): BufferRepository

    @Binds
    abstract fun bindEvidenceRepository(impl: EvidenceRepositoryImpl): EvidenceRepository

    @Binds
    abstract fun bindFrameUploadRepository(impl: FrameUploadRepositoryImpl): FrameUploadRepository
}
