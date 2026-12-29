package fr.lulu.unison.ui.theme

import androidx.annotation.DrawableRes
import fr.lulu.unison.R

/**
 * Icônes grasses, celles de Material 3 et celles choisies dans les réglages : Material Symbols arrondies, graisse 700 (Google, licence Apache 2.0). Les écrans
 * continuent de nommer les icônes Mingcute ; [of] donne leur équivalent gras.
 */
object Symbols {
    /** L'icône à dessiner pour [icon], d'après l'habillage et le réglage. */
    @DrawableRes
    fun of(@DrawableRes icon: Int): Int = if (Skin.current.boldIcons) bold(icon) else icon

    /** L'équivalent gras de [icon], ou [icon] s'il n'y en a pas. */
    @DrawableRes
    fun bold(@DrawableRes icon: Int): Int = when (icon) {
        R.drawable.ic_add_line -> R.drawable.sym_add
        R.drawable.ic_album_line -> R.drawable.sym_album
        R.drawable.ic_bluetooth_line -> R.drawable.sym_bluetooth
        R.drawable.ic_car_fill -> R.drawable.sym_directions_car
        R.drawable.ic_check_line -> R.drawable.sym_check
        R.drawable.ic_close_line -> R.drawable.sym_close
        R.drawable.ic_delete_line -> R.drawable.sym_delete
        R.drawable.ic_disc_line -> R.drawable.sym_album_fill
        R.drawable.ic_down_line -> R.drawable.sym_expand_more
        R.drawable.ic_download_line -> R.drawable.sym_download
        R.drawable.ic_downloaded_fill -> R.drawable.sym_download_done
        R.drawable.ic_edit_line -> R.drawable.sym_edit
        R.drawable.ic_exit_line -> R.drawable.sym_logout
        R.drawable.ic_eye_line -> R.drawable.sym_visibility
        R.drawable.ic_eye_off_line -> R.drawable.sym_visibility_off
        R.drawable.ic_fire_fill -> R.drawable.sym_local_fire_department
        R.drawable.ic_group_fill -> R.drawable.sym_group_fill
        R.drawable.ic_group_line -> R.drawable.sym_group
        R.drawable.ic_handle_line -> R.drawable.sym_drag_handle
        R.drawable.ic_headphone_fill -> R.drawable.sym_headphones_fill
        R.drawable.ic_headphone_line -> R.drawable.sym_headphones
        R.drawable.ic_heart_fill -> R.drawable.sym_favorite_fill
        R.drawable.ic_heart_line -> R.drawable.sym_favorite
        R.drawable.ic_history_line -> R.drawable.sym_history
        R.drawable.ic_home_fill -> R.drawable.sym_home_fill
        R.drawable.ic_home_line -> R.drawable.sym_home
        R.drawable.ic_import_line -> R.drawable.sym_input
        R.drawable.ic_info_line -> R.drawable.sym_info
        R.drawable.ic_language_line -> R.drawable.sym_language
        R.drawable.ic_left_line -> R.drawable.sym_arrow_back
        R.drawable.ic_library_fill -> R.drawable.sym_library_music_fill
        R.drawable.ic_library_line -> R.drawable.sym_library_music
        R.drawable.ic_link_line -> R.drawable.sym_link
        R.drawable.ic_lock_line -> R.drawable.sym_lock
        R.drawable.ic_lyrics_fill -> R.drawable.sym_lyrics_fill
        R.drawable.ic_lyrics_line -> R.drawable.sym_lyrics
        R.drawable.ic_mail_line -> R.drawable.sym_mail
        R.drawable.ic_mic_fill -> R.drawable.sym_mic
        R.drawable.ic_moon_fill -> R.drawable.sym_bedtime
        R.drawable.ic_more_line -> R.drawable.sym_more_vert
        R.drawable.ic_music_fill -> R.drawable.sym_music_note
        R.drawable.ic_music_line -> R.drawable.sym_music_note
        R.drawable.ic_next_fill -> R.drawable.sym_skip_next
        R.drawable.ic_pause_fill -> R.drawable.sym_pause
        R.drawable.ic_phone_line -> R.drawable.sym_smartphone
        R.drawable.ic_play_fill -> R.drawable.sym_play_arrow
        R.drawable.ic_prev_fill -> R.drawable.sym_skip_previous
        R.drawable.ic_qrcode_line -> R.drawable.sym_qr_code_2
        R.drawable.ic_queue_line -> R.drawable.sym_queue_music
        R.drawable.ic_radio_line -> R.drawable.sym_radio
        R.drawable.ic_refresh_line -> R.drawable.sym_refresh
        R.drawable.ic_repeat_line -> R.drawable.sym_repeat
        R.drawable.ic_repeat_one_line -> R.drawable.sym_repeat_one
        R.drawable.ic_right_line -> R.drawable.sym_chevron_right
        R.drawable.ic_scan_line -> R.drawable.sym_qr_code_scanner
        R.drawable.ic_search_fill -> R.drawable.sym_search
        R.drawable.ic_search_line -> R.drawable.sym_search
        R.drawable.ic_settings_fill -> R.drawable.sym_settings
        R.drawable.ic_settings_line -> R.drawable.sym_settings
        R.drawable.ic_share_line -> R.drawable.sym_share
        R.drawable.ic_shuffle_line -> R.drawable.sym_shuffle
        R.drawable.ic_sparkles_fill -> R.drawable.sym_auto_awesome
        R.drawable.ic_sparkles_line -> R.drawable.sym_auto_awesome
        R.drawable.ic_star_fill -> R.drawable.sym_star
        R.drawable.ic_storage_line -> R.drawable.sym_storage
        R.drawable.ic_time_line -> R.drawable.sym_schedule
        R.drawable.ic_user_add_line -> R.drawable.sym_person_add
        R.drawable.ic_user_fill -> R.drawable.sym_person_fill
        R.drawable.ic_user_line -> R.drawable.sym_person
        R.drawable.ic_wifi_line -> R.drawable.sym_wifi
        else -> icon
    }
}
