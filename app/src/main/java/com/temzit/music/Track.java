package com.temzit.music;

import android.net.Uri;

final class Track {
    final long id;
    final String title, artist, album;
    final long duration;
    final Uri uri;
    final long albumId;
    int year;
    final String search;

    Track(long id, String title, String artist, String album, long duration, Uri uri, long albumId) {
        this.id = id; this.title = title; this.artist = artist; this.album = album;
        this.duration = duration; this.uri = uri; this.albumId = albumId;
        this.search = (title + " " + artist + " " + album).toLowerCase(java.util.Locale.ROOT);
    }
}
