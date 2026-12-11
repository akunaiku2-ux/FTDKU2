package com.custom.teldrive.nativeapp.ui

import com.custom.teldrive.nativeapp.ui.home.HomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeViewModelTest {

    @Test
    fun `formatSize scales cleanly up to petabytes`() {
        assertEquals("0 B", HomeViewModel.formatSize(0))
        assertEquals("512 B", HomeViewModel.formatSize(512))
        assertEquals("1 KB", HomeViewModel.formatSize(1024))
        assertEquals("1 MB", HomeViewModel.formatSize(1024 * 1024))
        assertEquals("2 GB", HomeViewModel.formatSize(2L * 1024 * 1024 * 1024))
        assertEquals("100 TB", HomeViewModel.formatSize(100L * 1024 * 1024 * 1024 * 1024))
        assertEquals("1.5 PB", HomeViewModel.formatSize((1.5 * 1024 * 1024 * 1024 * 1024 * 1024).toLong()))
    }
}
