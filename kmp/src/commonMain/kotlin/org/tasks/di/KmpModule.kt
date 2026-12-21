package org.tasks.di

import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module

@Module
@ComponentScan("org.tasks", "com.todoroo")
class KmpModule

val kmpModule: org.koin.core.module.Module = KmpModule().module()
