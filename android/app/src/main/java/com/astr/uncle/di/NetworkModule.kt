package com.astr.uncle.di

import com.astr.uncle.BuildConfig
import com.astr.uncle.core.network.AuthInterceptor
import com.astr.uncle.core.network.SslPinningInterceptor
import com.astr.uncle.core.network.DynamicBaseUrlInterceptor
import com.astr.uncle.core.utils.Constants
import com.astr.uncle.data.remote.AuthApiService
import com.astr.uncle.data.remote.FrameUploadApiService
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = GsonBuilder().create()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        sslPinningInterceptor: SslPinningInterceptor,
        dynamicBaseUrlInterceptor: DynamicBaseUrlInterceptor
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(Constants.HTTP_TIMEOUT_CONNECT_S, TimeUnit.SECONDS)
            .readTimeout(Constants.HTTP_TIMEOUT_READ_S, TimeUnit.SECONDS)
            .writeTimeout(Constants.HTTP_TIMEOUT_WRITE_S, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .addHeader("ngrok-skip-browser-warning", "true")
                    .build()
                chain.proceed(request)
            }
            .addInterceptor(dynamicBaseUrlInterceptor)
            .addInterceptor(authInterceptor)
            .addInterceptor(sslPinningInterceptor)

        if (BuildConfig.DEBUG) {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            }
            builder.addInterceptor(logging)
        }

        SslPinningInterceptor.buildPinner()?.let { pinner ->
            builder.certificatePinner(pinner)
        }

        return builder.build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, gson: Gson): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideAuthApiService(retrofit: Retrofit): AuthApiService {
        return retrofit.create(AuthApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideFrameUploadApiService(retrofit: Retrofit): FrameUploadApiService {
        return retrofit.create(FrameUploadApiService::class.java)
    }
}
