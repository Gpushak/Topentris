package com.topentris.ui

import android.content.Context
import java.io.File

internal fun previewFile(context: Context, name: String): File? = File(context.filesDir, "void/$name.json").takeIf { it.isFile && it.length() <= 4_000_000 }
