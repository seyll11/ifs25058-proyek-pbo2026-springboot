package id.seirama.usecase;

import id.seirama.domain.exception.DomainNotFoundException;
import id.seirama.domain.port.MusicPersistencePort;
import id.seirama.domain.port.PlayHistoryPort;
import id.seirama.model.*;
import id.seirama.usecase.port.TransactionBoundary;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UsecaseCoverageTest {
    private final MusicPersistencePort port = mock(MusicPersistencePort.class);
    private final MusicService music = new MusicService(port, new TransactionBoundary() {
        @Override
        public <T> T execute(Supplier<T> operation) {
            return operation.get();
        }

        @Override
        public void execute(Runnable operation) {
            operation.run();
        }
    });

    private static Song song(long id, String title, String genre, String note) {
        return new Song(id, title, "Artis", genre, 2001, note, LocalDateTime.now());
    }

    private Playlist prepare(Song first, Song second) {
        Playlist playlist = new Playlist(1L, "A", null, null, "focus", new Timestamps(null, null), List.of());
        List<PlaylistTrack> tracks = new ArrayList<>(List.of(
                new PlaylistTrack(1L, first, 0), new PlaylistTrack(1L, second, 1)));
        when(port.findPlaylistById(1L)).thenReturn(Optional.of(playlist));
        when(port.findSongById(1L)).thenReturn(Optional.of(first));
        when(port.findTracksByPlaylist(playlist)).thenReturn(tracks);
        return playlist;
    }

    @Test
    void reordersMovesAndRemovesTracks() {
        Song first = song(1L, "a", "pop", null);
        Song second = song(2L, "b", "pop", null);
        Playlist playlist = prepare(first, second);

        music.moveSong(1L, 1L, 1);
        music.moveSong(1L, 99L, 1);
        music.moveSong(1L, 1L, -5);
        music.moveSong(1L, 1L, 5);
        music.removeSong(1L, 1L);
        music.deletePlaylist(1L);

        verify(port).deleteTrack(playlist, first);
        verify(port).deletePlaylist(playlist);
        List<Long> invalid = List.of(1L);
        assertThrows(IllegalArgumentException.class, () -> music.reorderSongs(1L, invalid));
    }

    @Test
    void handlesJournalsAndMissingData() {
        ActivityJournal journal = new ActivityJournal("Belajar", 3, "n", null, LocalDate.now());
        when(port.findJournalById(1L)).thenReturn(Optional.of(journal));

        assertSame(journal, music.journal(1L));
        music.deleteJournal(1L);

        verify(port).deleteJournal(journal);
        assertThrows(DomainNotFoundException.class, () -> music.journal(2L));
        assertThrows(DomainNotFoundException.class, () -> music.song(2L));
        assertThrows(DomainNotFoundException.class, () -> music.playlist(2L));
    }

    @Test
    void summarisesEmptyLibrary() {
        var result = music.insights();

        assertEquals("—", result.get("averageEnergy"));
        assertNull(result.get("earliestYear"));
    }

    @Test
    void recommendsByActivity() {
        var service = new ActivityRecommendationService();
        List<Song> songs = List.of(song(1L, "Study piano", "lofi", "fokus belajar"), song(2L, "x", null, null));

        assertEquals(1L, service.recommend(Activity.STUDY, songs, 1).get(0).getId());
        assertEquals(1, service.recommend(null, songs, 0).size());
        assertTrue(service.recommend(null, null, 3).isEmpty());
        assertTrue(service.recommend(null, List.of(), 3).isEmpty());
        assertEquals(1, service.countMatching(Activity.STUDY, songs));
        assertEquals(0, service.countMatching(null, songs));
        assertEquals(0, service.countMatching(Activity.STUDY, null));
        assertTrue(service.resolveActivity(null).isEmpty());
        assertTrue(service.resolveActivity(" ").isEmpty());
        assertTrue(service.resolveActivity("zzz").isEmpty());
        assertTrue(service.resolveActivity("belajar").isPresent());
        assertTrue(service.resolveActivity("mau olahraga pagi").isPresent());
    }

    @Test
    void cleansPlayHistoryInput() {
        PlayHistoryPort history = mock(PlayHistoryPort.class);
        when(history.save(any())).thenAnswer(call -> call.getArgument(0));
        var service = new PlayHistoryService(history);

        PlayEvent event = service.recordPlay("u", "t".repeat(200), " ", "lain");

        assertEquals(160, event.getTitle().length());
        assertEquals("audio", event.getKind());
        assertThrows(IllegalArgumentException.class, () -> service.recordPlay(null, "t", null, "video"));
        assertThrows(IllegalArgumentException.class, () -> service.recordPlay("u", " ", null, "video"));
        assertTrue(service.recent(null, 1).isEmpty());
        assertTrue(service.recent(" ", 1).isEmpty());
        assertEquals(0, service.countForUser(null));
        assertTrue(service.playsByUser(0).isEmpty());
        assertEquals(7, service.lastSevenDays().size());
    }
}
