package com.myapplication.android.builder

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

internal abstract class HasSourceFiles : ValueSource<Boolean, HasSourceFiles.Parameters> {
    interface Parameters : ValueSourceParameters {
        val sourceDirectories: ConfigurableFileCollection
    }

    override fun obtain(): Boolean = !parameters.sourceDirectories.asFileTree.isEmpty
}
