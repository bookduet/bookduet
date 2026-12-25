package org.bookduet.source.phone

import android.os.ParcelFileDescriptor
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowParcelFileDescriptor

@Implements(ParcelFileDescriptor::class)
class FilesOfTests : ShadowParcelFileDescriptor() {
    @Implementation
    public override fun getStatSize() = if (areInCloud) -1L else super.getStatSize()

    companion object {
        /** A cloud sends a stream, whose length no one knows. */
        @Volatile var areInCloud = false
    }
}
