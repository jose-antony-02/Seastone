package com.joseantony.seastone.focus

/** "1 minute", "2 minutes". */
fun counted(number: Number, word: String): String =
    if (number.toLong() == 1L) "1 $word" else "$number ${word}s"
