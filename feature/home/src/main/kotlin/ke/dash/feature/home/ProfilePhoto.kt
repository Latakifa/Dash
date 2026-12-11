package ke.dash.feature.home

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.profile.ProfilePhotoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfilePhotoViewModel @Inject constructor(private val repository: ProfilePhotoRepository) : ViewModel() {
    val photo = repository.photo
    private val _failed = MutableStateFlow(false)
    /** One-off: the picked file couldn't be read as a picture. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    init {
        viewModelScope.launch { runCatching { repository.load() } }
    }

    fun set(uri: Uri) {
        viewModelScope.launch { if (!runCatching { repository.set(uri) }.getOrDefault(false)) _failed.value = true }
    }

    fun remove() {
        viewModelScope.launch { runCatching { repository.remove() } }
    }

    fun onFailedShown() {
        _failed.value = false
    }
}

/**
 * The Android photo picker (no storage permission needed; the app only sees the one photo chosen).
 * Returns a function that opens it.
 */
@Composable
internal fun rememberProfilePhotoPicker(viewModel: ProfilePhotoViewModel): () -> Unit {
    val context = LocalContext.current
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    val message = stringResource(R.string.profile_photo_failed)
    LaunchedEffect(failed) {
        if (failed) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.onFailedShown()
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.set(uri)
    }
    return remember(launcher) {
        { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

/** Round profile photo, or a person icon when there is none. A pencil badge shows it can be changed. */
@Composable
internal fun ProfileAvatar(
    viewModel: ProfilePhotoViewModel,
    size: Dp,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val bitmap by viewModel.photo.collectAsStateWithLifecycle()
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val label = stringResource(if (image == null) R.string.profile_photo_add else R.string.profile_photo_change)
    val clickable = if (onClick != null) Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick) else Modifier
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .then(clickable),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(image, contentDescription = stringResource(R.string.profile_photo), contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            } else {
                Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size * 0.55f))
            }
        }
        if (onClick != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.36f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Create, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.2f))
            }
        }
    }
}
