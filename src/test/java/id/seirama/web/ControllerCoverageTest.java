package id.seirama.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import id.seirama.domain.exception.DomainNotFoundException;
import id.seirama.model.*;
import id.seirama.service.AccountService;
import id.seirama.usecase.ActivityRecommendationService;
import id.seirama.usecase.MusicService;
import id.seirama.usecase.PlayHistoryService;
import id.seirama.usecase.dto.GeneratedPlaylistDraft;
import id.seirama.usecase.port.AudioSearchPort;
import id.seirama.usecase.port.MusicAiPort;
import id.seirama.web.form.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.support.SessionStatus;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ControllerCoverageTest {
    private final MusicService music = mock(MusicService.class);
    private final MusicAiPort ai = mock(MusicAiPort.class);
    private final AudioSearchPort audio = mock(AudioSearchPort.class);
    private final PlayHistoryService history = mock(PlayHistoryService.class);
    private final AccountService accounts = mock(AccountService.class);
    private final Authentication auth = mock(Authentication.class);
    private final BindingResult ok = mock(BindingResult.class);
    private final BindingResult bad = mock(BindingResult.class);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
    private final Song song = new Song(1L, "Judul", "Artis", "pop", 2000, "santai", LocalDateTime.now());
    private final Playlist playlist = new Playlist(1L, "Nama", "d", "belajar", "focus",
            new Timestamps(LocalDateTime.now(), LocalDateTime.now()), List.of(new PlaylistTrack(1L, song, 0)));
    private final ActivityJournal journal = new ActivityJournal("Belajar", 3, "n", song, LocalDate.now());
    private final SeiramaController web = new SeiramaController(music, ai, audio,
            new ActivityRecommendationService(), history, new ObjectMapper());

    ControllerCoverageTest() {
        when(bad.hasErrors()).thenReturn(true);
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("budi");
        when(music.songs()).thenReturn(List.of(song));
        when(music.song(1L)).thenReturn(song);
        when(music.playlists()).thenReturn(List.of(playlist, playlist));
        when(music.playlist(1L)).thenReturn(playlist);
        when(music.journals()).thenReturn(List.of(journal));
        when(music.journal(1L)).thenReturn(journal);
    }

    @Test
    void showsPages() {
        assertEquals("home", web.home(model, auth));
        assertEquals("home", web.home(model, null));
        assertEquals("discover", web.discover(model, auth));
        assertEquals("discover", web.discover(model, null));
        assertEquals("songs", web.songs(null, model));
        for (String q : List.of(" ", "judul", "artis", "pop", "santai", "zzz")) {
            assertEquals("songs", web.songs(q, model));
        }
        assertEquals("song-form", web.newSong(model));
        assertEquals("song-form", web.editSong(1L, model));
        assertEquals("playlist-form", web.newPlaylist(model));
        assertEquals("playlist-form", web.editPlaylist(1L, model));
        assertEquals("journal-form", web.newJournal(model));
        assertEquals("journal-form", web.editJournal(1L, model));
        assertEquals("recent", web.recentlyPlayed(model, auth));
        assertEquals("recent", web.recentlyPlayed(model, null));
        assertEquals("theme", web.themePage(model));
        assertEquals("not-found", web.notFound(new DomainNotFoundException("x"), model));
        for (String activity : List.of("fokus", "gym", "travel", "masak", "sleep", "nongkrong", "zzz", " ")) {
            assertEquals("ai", web.aiPage(activity, model));
        }
    }

    @Test
    void changesData() {
        var songForm = new SongForm(song);
        var playlistForm = new PlaylistForm(playlist);
        var journalForm = new JournalForm(journal);

        assertEquals("song-form", web.updateSong(1L, songForm, bad, model, redirect));
        assertEquals("redirect:/songs", web.updateSong(1L, songForm, ok, model, redirect));
        assertEquals("playlist-form", web.createPlaylist(playlistForm, bad, model, redirect));
        assertEquals("playlist-form", web.updatePlaylist(1L, playlistForm, bad, model, redirect));
        assertEquals("redirect:/playlists/1", web.updatePlaylist(1L, playlistForm, ok, model, redirect));
        assertEquals("redirect:/playlists", web.deletePlaylist(1L, redirect));
        assertEquals("redirect:/playlists/1", web.removeTrack(1L, 1L, redirect));
        assertEquals("redirect:/playlists/1", web.moveTrack(1L, 1L, "up", redirect));
        assertEquals("redirect:/playlists/1", web.moveTrack(1L, 1L, "down", redirect));
        assertThrows(IllegalArgumentException.class, () -> web.moveTrack(1L, 1L, "kiri", redirect));
        assertEquals("redirect:/audio", web.shufflePlaylist(1L, redirect));
        assertEquals("journal-form", web.createJournal(journalForm, bad, model, redirect));
        assertEquals("journal-form", web.updateJournal(1L, journalForm, bad, model, redirect));
        assertEquals("redirect:/journal", web.updateJournal(1L, journalForm, ok, model, redirect));
        assertEquals("redirect:/journal", web.deleteJournal(1L, redirect));
        when(music.playlist(2L)).thenReturn(new Playlist("k", null, null, null));
        assertEquals("redirect:/playlists/2", web.shufflePlaylist(2L, redirect));
    }

    @Test
    void handlesAi() {
        var draft = new GeneratedPlaylistDraft("n", "d", "t", "focus",
                List.of(new GeneratedPlaylistDraft.Track("new", null, "t", "a", "g", 2000, "r")));
        when(music.saveGeneratedPlaylist(draft)).thenReturn(playlist);
        SessionStatus session = mock(SessionStatus.class);
        assertEquals("redirect:/playlists/1", web.saveGeneratedPlaylist(draft, session, redirect));
        assertThrows(IllegalArgumentException.class, () -> web.saveGeneratedPlaylist(null, session, redirect));
        var noTracks = new GeneratedPlaylistDraft("n", "d", "t", "focus", null);
        assertThrows(IllegalArgumentException.class,
                () -> web.saveGeneratedPlaylist(noTracks, session, redirect));
        var emptyTracks = new GeneratedPlaylistDraft("n", "d", "t", "focus", List.of());
        assertThrows(IllegalArgumentException.class,
                () -> web.saveGeneratedPlaylist(emptyTracks, session, redirect));

        for (String mode : List.of("recommend", "playlist", "theme", "x")) {
            assertEquals("ai", web.askAi(mode, "belajar", model));
        }
        assertEquals("ai", web.askAi("recommend", " ", model));
        assertEquals("ai", web.composeSoundscape(" ", model));
        assertEquals("ai", web.composeSoundscape("x", model));
        assertEquals("theme", web.explainTheme(" ", "a", null, model));
        assertEquals("theme", web.explainTheme("t", " ", " ", model));
        assertEquals("theme", web.explainTheme("t", "a", "pop", model));

        for (RuntimeException failure : List.of(new IllegalStateException("x"), new RestClientException("x"))) {
            doThrow(failure).when(ai).answer(any(), any(), any());
            doThrow(failure).when(ai).generatePlaylistDraft(any(), anyInt(), any());
            doThrow(failure).when(ai).composeSoundscape(any());
            assertEquals("ai", web.askAi("recommend", "x", model));
            assertEquals("ai", web.askAi("playlist", "x", model));
            assertEquals("ai", web.composeSoundscape("x", model));
            assertEquals("theme", web.explainTheme("t", "a", null, model));
        }
        doThrow(new RestClientException("x")).when(audio).findPreview(any(), any());
        doThrow(new RestClientException("x")).when(audio).findVideos(any(), any());
        assertEquals("audio", web.audioPage("t", null, model));
        assertEquals("audio", web.audioPage(" ", "a", model));
        assertEquals("audio", web.audioPage(null, null, model));
    }

    @Test
    void handlesAdminAndProfile() {
        var admin = new AdminController(accounts, music, history);
        var account = new UserAccount(1L, "budi", "h", new UserAccount.Profile("Budi", "b@x.id"),
                new UserAccount.Access(UserRole.USER, true, null), new UserAccount.Timeline(null, null));
        when(accounts.all()).thenReturn(List.of(account));
        when(accounts.require(1L)).thenReturn(account);
        when(accounts.findByUsername("budi")).thenReturn(Optional.of(account));

        assertEquals("admin/dashboard", admin.dashboard(model));
        for (String q : List.of(" ", "budi", "x.id", "nama", "belajar", "judul", "artis", "pop", "zzz")) {
            assertEquals("admin/users", admin.users(q, model));
            assertEquals("admin/music", admin.music(q, model));
            assertEquals("admin/playlists", admin.playlists(q, model));
        }
        assertEquals("admin/users", admin.users(null, model));
        assertEquals("admin/music", admin.music(null, model));
        assertEquals("admin/playlists", admin.playlists(null, model));

        var create = new UserCreateForm();
        create.setUsername("dini");
        create.setPassword("password123");
        var edit = new UserEditForm(account);
        edit.setNewPassword("password123");
        assertEquals("admin/user-form", admin.createUser(create, bad, model, redirect));
        assertEquals("redirect:/admin/users", admin.createUser(create, ok, model, redirect));
        assertEquals("redirect:/admin/users", admin.updateUser(1L, edit, ok, model, redirect));
        assertEquals("admin/user-form", admin.updateUser(1L, edit, bad, model, redirect));

        var profile = new ProfileController(accounts, history);
        assertEquals("profile", profile.updateProfile(new ProfileForm(account), bad, auth, model, redirect));
        assertEquals("redirect:/profile",
                profile.updateProfile(new ProfileForm(account), ok, auth, model, redirect));
        assertEquals("profile", profile.changePassword(new PasswordForm(), bad, auth, model, redirect));
        assertEquals("redirect:/profile", profile.changePassword(new PasswordForm(), ok, auth, model, redirect));

        var error = new IllegalArgumentException("x");
        when(accounts.createByAdmin(any(), any(), any(), any(), any())).thenThrow(error);
        when(accounts.adminUpdate(anyLong(), any(), any(), any(), anyBoolean(), any(), any())).thenThrow(error);
        when(accounts.updateProfile(anyLong(), any(), any())).thenThrow(error);
        when(accounts.delete(anyLong(), any())).thenThrow(error);
        doThrow(error).when(accounts).toggleActive(anyLong());
        doThrow(error).when(accounts).changePassword(anyLong(), any(), any(), any());
        assertEquals("admin/user-form", admin.createUser(create, ok, model, redirect));
        assertEquals("admin/user-form", admin.updateUser(1L, edit, ok, model, redirect));
        assertEquals("redirect:/admin/users", admin.toggleUser(1L, redirect));
        assertEquals("redirect:/admin/users", admin.deleteUser(1L, auth, redirect));
        assertEquals("profile", profile.updateProfile(new ProfileForm(account), ok, auth, model, redirect));
        assertEquals("profile", profile.changePassword(new PasswordForm(), ok, auth, model, redirect));

        var authController = new AuthController(accounts);
        assertEquals("redirect:/", authController.login(auth));
        assertEquals("redirect:/", authController.registerPage(model, auth));
        assertEquals("login", authController.login(null));
        when(accounts.register(any(), any(), any(), any())).thenThrow(error);
        assertEquals("register", authController.register(new RegisterForm(), ok, redirect));
        assertEquals("register", authController.register(new RegisterForm(), bad, redirect));

        var api = new PlayHistoryApiController(history);
        assertEquals(401, api.recordPlay("t", null, "audio", null).getStatusCode().value());
        when(history.recordPlay(any(), any(), any(), any())).thenThrow(error);
        assertEquals(400, api.recordPlay("t", null, "audio", auth).getStatusCode().value());
    }
}
