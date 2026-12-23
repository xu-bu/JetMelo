package com.rcmiku.music.viewModel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rcmiku.music.constants.userIdKye
import com.rcmiku.music.data.favoriteSongIdsDatastore
import com.rcmiku.music.utils.FavoritePlaylistCache
import com.rcmiku.music.utils.dataStore
import com.rcmiku.ncmapi.api.account.AccountApi
import com.rcmiku.ncmapi.api.playlist.PlaylistApi
import com.rcmiku.ncmapi.model.PlaylistDetailResponse
import com.rcmiku.ncmapi.model.PlaylistInfoResponse
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.Job

@HiltViewModel
class PlaylistScreenViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context
) :
    ViewModel() {
    private val noCache = savedStateHandle.get<Boolean>("noCache") ?: false
    private val limit = savedStateHandle.get<Int>("limit")

    /** Null on the "my music" tab until the liked-music playlist id is looked up. */
    private var playlistId: Long? = savedStateHandle.get<Long>("playlistId")

    /** True for the "liked music" page, which gets a search field. */
    val isFavorites: Boolean = noCache
    private val _playlistDetail =
        MutableStateFlow<PlaylistDetailResponse?>(null)
    val playlistDetail: StateFlow<PlaylistDetailResponse?> =
        _playlistDetail.asStateFlow()

    private val _playlistInfo =
        MutableStateFlow<PlaylistInfoResponse?>(null)
    val playlistInfo: StateFlow<PlaylistInfoResponse?> =
        _playlistInfo.asStateFlow()

    init {
        viewModelScope.launch {
            if (noCache) {
                // Show the copy saved on disk first, so the page also opens without a network.
                val saved = FavoritePlaylistCache.load(context)
                if (playlistId == null) playlistId = saved?.playlistId
                saved?.detail?.takeIf { it.playlist.id == playlistId }?.let {
                    if (_playlistDetail.value == null) _playlistDetail.value = it
                }
                if (playlistId == null) playlistId = resolveFavoriteId()
                fetchWithObserver()
            }
            else
                playlistId?.let { id ->
                    limit?.let { limit ->
                        _playlistDetail.value = PlaylistApi.playlistDetail(
                            id = id,
                            limit = limit,
                        ).getOrNull()
                    }
                    fetchPlaylistInfo()
                }
        }
    }

    fun refresh(): Job = viewModelScope.launch {
        playlistId?.let { id ->
            val detail = if (noCache) PlaylistApi.playlistV6Detail(id).getOrNull()
            else limit?.let { PlaylistApi.playlistDetail(id = id, limit = it).getOrNull() }
            detail?.let {
                _playlistDetail.value = it
                if (noCache) rememberFavoriteDetail(it)
            }
            PlaylistApi.playlistInfo(id).getOrNull()?.let { _playlistInfo.value = it }
        }
    }

    private fun fetchWithObserver() {
        viewModelScope.launch {
            context.favoriteSongIdsDatastore.data.distinctUntilChanged().collectLatest {
                playlistId?.let { id ->
                    AccountApi.favoriteSongLikeChange().onSuccess {
                        PlaylistApi.playlistV6Detail(id = id).getOrNull()?.let {
                            _playlistDetail.value = it
                            rememberFavoriteDetail(it)
                        }
                    }
                }
            }
        }
    }

    private fun fetchPlaylistInfo() {
        viewModelScope.launch {
            playlistId?.let {
                _playlistInfo.value = PlaylistApi.playlistInfo(it).getOrNull()
            }
        }
    }

    fun playlistSub(isSub: Boolean) {
        viewModelScope.launch {
            playlistId?.let {
                PlaylistApi.playlistSub(id = it, isSub = isSub).onSuccess {
                    fetchPlaylistInfo()
                }
            }
        }
    }

    /** The liked-music playlist id of the signed-in account; waits until someone is signed in. */
    private suspend fun resolveFavoriteId(): Long? {
        val userId = context.dataStore.data.map { it[userIdKye] ?: 0L }.first { it > 0L }
        return AccountApi.favoriteSong(userId).getOrNull()?.data?.id?.also {
            FavoritePlaylistCache.save(context, it)
        }
    }

    /** Saves the freshly loaded liked-music list on disk, the page's only cache. */
    private suspend fun rememberFavoriteDetail(detail: PlaylistDetailResponse) {
        FavoritePlaylistCache.save(context, detail.playlist.id, detail)
    }
}
