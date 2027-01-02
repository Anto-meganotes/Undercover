package com.meganotes.undercover.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoPickerTest {

    @Test
    fun noPreviousPhotoMeansNothingToDelete() {
        assertNull(replacedPhotoToDelete(null, "content://photo/new"))
    }

    @Test
    fun replacedPhotoIsDeletedOnceNewUriIsPersisted() {
        assertEquals(
            "content://photo/old",
            replacedPhotoToDelete("content://photo/old", "content://photo/new")
        )
    }

    @Test
    fun identicalUriIsNotDeletedBecauseStillReferenced() {
        assertNull(replacedPhotoToDelete("content://photo/same", "content://photo/same"))
    }
}
