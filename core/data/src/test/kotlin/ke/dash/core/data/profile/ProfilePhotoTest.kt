package ke.dash.core.data.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePhotoTest {
    @Test fun largePhotosAreReadSmaller() {
        // 4000×3000 camera photo: read at 1/4 (1000×750), still above 512 on the short side.
        assertEquals(4, FileProfilePhoto.sampleSize(4000, 3000, 512))
    }

    @Test fun smallPhotosAreReadWhole() {
        assertEquals(1, FileProfilePhoto.sampleSize(600, 800, 512))
        assertEquals(1, FileProfilePhoto.sampleSize(300, 300, 512))
    }
}
