package com.example.gestorempresa.di

import com.example.gestorempresa.data.quickregistration.FirebaseQuickRegistrationRepository
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class QuickRegistrationModule {
    @Binds @Singleton abstract fun repository(impl: FirebaseQuickRegistrationRepository): QuickRegistrationRepository
}
