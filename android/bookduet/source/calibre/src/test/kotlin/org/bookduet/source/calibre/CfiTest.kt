package org.bookduet.source.calibre

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CfiTest {
    @Test
    fun `a place is the same in both`() {
        assertThat(Cfi.fromCalibre("epubcfi(/4/2/6:3)")).isEqualTo("epubcfi(/6/4!/2/6:3)")
        assertThat(Cfi.toCalibre("epubcfi(/6/4!/2/6:3)")).isEqualTo("epubcfi(/4/2/6:3)")
        assertThat(Cfi.toCalibre("epubcfi(/6/4[id]!/4/2,/1:0,/1:5)")).isEqualTo("epubcfi(/4/4/2/1:0)")
        assertThat(Cfi.toCalibre("12000")).isNull()
        assertThat(Cfi.fromCalibre("page 3")).isNull()
    }

    @Test
    fun `a passage is the same in both`() {
        val cfi = Cfi.passage(1, "/4/2/1:0", "/4/6/1:12")
        assertThat(cfi).isEqualTo("epubcfi(/6/4!/4,/2/1:0,/6/1:12)")
        assertThat(Cfi.parts(cfi)).isEqualTo(Triple(1, "/4/2/1:0", "/4/6/1:12"))
        assertThat(Cfi.passage(0, "/2/1:3", "/2/1:9")).isEqualTo("epubcfi(/6/2!/2,/1:3,/1:9)")
        assertThat(Cfi.parts("epubcfi(/6/2)")).isNull()
    }
}
