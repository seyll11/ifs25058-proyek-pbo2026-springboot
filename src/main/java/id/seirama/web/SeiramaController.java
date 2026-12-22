package id.seirama.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.seirama.domain.exception.DomainNotFoundException;
import id.seirama.model.Activity;
import id.seirama.model.ActivityJournal;
import id.seirama.model.PlayEvent;
import id.seirama.model.Playlist;
import id.seirama.model.Song;
import id.seirama.usecase.ActivityRecommendationService;
import id.seirama.usecase.PlayHistoryService;
import id.seirama.usecase.dto.GeneratedPlaylistDraft;
import id.seirama.usecase.dto.SoundscapeBlueprint;
import id.seirama.usecase.port.AudioSearchPort;
import id.seirama.usecase.port.AudioSearchPort.VideoSearch;
import id.seirama.usecase.port.MusicAiPort;
import id.seirama.usecase.MusicService;
import id.seirama.web.form.JournalForm;
import id.seirama.web.form.PlaylistForm;
import id.seirama.web.form.SongForm;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.support.SessionStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.SecureRandom;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
@SessionAttributes("generatedDraft")
public class SeiramaController {
    private static final String SONGS = "songs";
    private static final String PLAYLISTS = "playlists";
    private static final String ACTIVITIES = "activities";
    private static final String ACTIVE_TAB = "activeTab";
    private static final String SONG_FORM = "song-form";
    private static final String NOTICE = "notice";
    private static final String REDIRECT_SONGS = "redirect:/songs";
    private static final String PLAYLIST_FORM = "playlist-form";
    private static final String PLAYLIST = "playlist";
    private static final String ERROR = "error";
    private static final String REDIRECT_PLAYLISTS_PREFIX = "redirect:/playlists/";
    private static final String TITLE = "title";
    private static final String ARTIST = "artist";
    private static final String JOURNAL = "journal";
    private static final String JOURNAL_FORM = "journal-form";
    private static final String REDIRECT_JOURNAL = "redirect:/journal";
    private static final String INSIGHTS = "insights";
    private static final String RECOMMEND = "recommend";
    private static final String PROMPT = "prompt";
    private static final String THEME = "theme";
    private static final String SOUNDSCAPE_ERROR = "soundscapeError";
    private final MusicService music;
    private final MusicAiPort gemini;
    private final AudioSearchPort audio;
    private final ActivityRecommendationService recommendations;
    private final PlayHistoryService history;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public SeiramaController(MusicService music, MusicAiPort gemini,
                              AudioSearchPort audio, ActivityRecommendationService recommendations,
                              PlayHistoryService history, ObjectMapper objectMapper) {
        this.music = music;
        this.gemini = gemini;
        this.audio = audio;
        this.recommendations = recommendations;
        this.history = history;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/")
    public String home(Model model, Authentication authentication) {
        List<Song> songs = music.songs();
        List<Playlist> playlists = music.playlists();
        List<ActivityJournal> journals = music.journals();
        Activity currentActivity = journals.stream().findFirst()
                .flatMap(entry -> recommendations.resolveActivity(entry.getActivityLabel()))
                .orElse(null);
        List<Song> recommended = recommendations.recommend(currentActivity, songs, 6);
        List<Playlist> popular = popularPlaylists(playlists);
        List<PlayEvent> recent = authentication == null || !authentication.isAuthenticated()
                ? List.of() : history.recent(authentication.getName(), 6);

        model.addAttribute(SONGS, songs);
        model.addAttribute(PLAYLISTS, playlists);
        model.addAttribute("journals", journals);
        model.addAttribute("recommendedSongs", recommended);
        model.addAttribute("recommendationActivity", currentActivity);
        model.addAttribute("recommendationReason", currentActivity == null
                ? "Pilihan terbaru dari koleksimu"
                : "Dipilih untuk aktivitas " + currentActivity.getLabel().toLowerCase());
        model.addAttribute("popularPlaylists", popular);
        model.addAttribute("recentPlays", recent);
        model.addAttribute("journalCount", journals.size());
        model.addAttribute(ACTIVITIES, Activity.values());
        model.addAttribute(ACTIVE_TAB, "home");
        return "home";
    }

    @GetMapping("/discover")
    public String discover(Model model, Authentication authentication) {
        List<Song> songs = music.songs();
        List<Playlist> playlists = music.playlists();
        List<Song> newReleases = songs.stream()
                .sorted(Comparator.comparing(Song::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(8)
                .toList();
        List<String> trendingArtists = songs.stream()
                .map(Song::getArtist)
                .filter(artist -> artist != null && !artist.isBlank())
                .collect(Collectors.groupingBy(artist -> artist, Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .limit(8)
                .toList();
        List<Playlist> popular = popularPlaylists(playlists);
        List<PlayEvent> recent = authentication == null || !authentication.isAuthenticated()
                ? List.of() : history.recent(authentication.getName(), 5);

        model.addAttribute(SONGS, songs);
        model.addAttribute(PLAYLISTS, playlists);
        model.addAttribute("newReleases", newReleases);
        model.addAttribute("featuredSong", newReleases.isEmpty() ? null : newReleases.get(0));
        model.addAttribute("trendingArtists", trendingArtists);
        model.addAttribute("popularPlaylists", popular);
        model.addAttribute("recommendedSongs", recommendations.recommend(null, songs, 6));
        model.addAttribute("recentPlays", recent);
        model.addAttribute(ACTIVE_TAB, "discover");
        return "discover";
    }

    @GetMapping("/songs")
    public String songs(@RequestParam(required = false) String q, Model model) {
        List<Song> allSongs = music.songs();
        List<Song> songs = allSongs;
        if (q != null && !q.isBlank()) {
            String needle = q.trim().toLowerCase();
            songs = allSongs.stream()
                    .filter(song -> contains(song.getTitle(), needle)
                            || contains(song.getArtist(), needle)
                            || contains(song.getGenre(), needle)
                            || contains(song.getActivityNote(), needle))
                    .toList();
        }
        model.addAttribute(SONGS, songs);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("totalSongCount", allSongs.size());
        model.addAttribute("genres", allSongs.stream().map(Song::getGenre)
                .filter(genre -> genre != null && !genre.isBlank())
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList());
        model.addAttribute(ACTIVE_TAB, SONGS);
        return SONGS;
    }

    @GetMapping("/songs/new")
    public String newSong(Model model) {
        model.addAttribute("form", new SongForm());
        model.addAttribute(ACTIVE_TAB, SONGS);
        return SONG_FORM;
    }

    @PostMapping("/songs")
    public String createSong(@Valid @ModelAttribute("form") SongForm form, BindingResult result,
                             Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            model.addAttribute(ACTIVE_TAB, SONGS);
            return SONG_FORM;
        }
        music.saveSong(new Song(form.getTitle().trim(), form.getArtist().trim(), form.getGenre().trim(),
                form.getReleaseYear(), clean(form.getActivityNote())));
        redirect.addFlashAttribute(NOTICE, "Lagu berhasil ditambahkan.");
        return REDIRECT_SONGS;
    }

    @GetMapping("/songs/{id}/edit")
    public String editSong(@PathVariable long id, Model model) {
        model.addAttribute("form", new SongForm(music.song(id)));
        model.addAttribute("songId", id);
        model.addAttribute(ACTIVE_TAB, SONGS);
        return SONG_FORM;
    }

    @PostMapping("/songs/{id}")
    public String updateSong(@PathVariable long id, @Valid @ModelAttribute("form") SongForm form,
                             BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            model.addAttribute("songId", id);
            model.addAttribute(ACTIVE_TAB, SONGS);
            return SONG_FORM;
        }
        Song song = music.song(id);
        song.update(form.getTitle().trim(), form.getArtist().trim(), form.getGenre().trim(),
                form.getReleaseYear(), clean(form.getActivityNote()));
        music.saveSong(song);
        redirect.addFlashAttribute(NOTICE, "Data lagu berhasil diperbarui.");
        return REDIRECT_SONGS;
    }

    @PostMapping("/songs/{id}/delete")
    public String deleteSong(@PathVariable long id, RedirectAttributes redirect) {
        music.deleteSong(id);
        redirect.addFlashAttribute(NOTICE, "Lagu berhasil dihapus.");
        return REDIRECT_SONGS;
    }

    @GetMapping("/playlists")
    public String playlists(Model model) {
        model.addAttribute(PLAYLISTS, music.playlists());
        model.addAttribute(ACTIVE_TAB, PLAYLISTS);
        return PLAYLISTS;
    }

    @GetMapping("/playlists/new")
    public String newPlaylist(Model model) {
        model.addAttribute("form", new PlaylistForm());
        model.addAttribute(ACTIVE_TAB, PLAYLISTS);
        return PLAYLIST_FORM;
    }

    @PostMapping("/playlists")
    public String createPlaylist(@Valid @ModelAttribute("form") PlaylistForm form, BindingResult result,
                                 Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            model.addAttribute(ACTIVE_TAB, PLAYLISTS);
            return PLAYLIST_FORM;
        }
        music.savePlaylist(new Playlist(form.getName().trim(), clean(form.getDescription()),
                clean(form.getActivityTag()), Playlist.validCover(form.getCoverVariant())));
        redirect.addFlashAttribute(NOTICE, "Playlist berhasil dibuat.");
        return "redirect:/playlists";
    }

    @GetMapping("/playlists/{id}")
    public String playlistDetail(@PathVariable long id, Model model) {
        model.addAttribute(PLAYLIST, music.playlist(id));
        model.addAttribute(SONGS, music.songs());
        model.addAttribute(ACTIVE_TAB, PLAYLISTS);
        return "playlist-detail";
    }

    @GetMapping("/playlists/{id}/shuffle")
    public String shufflePlaylist(@PathVariable long id, RedirectAttributes redirect) {
        Playlist playlist = music.playlist(id);
        if (playlist.getTracks().isEmpty()) {
            redirect.addFlashAttribute(ERROR, "Playlist ini belum punya lagu untuk diputar.");
            return REDIRECT_PLAYLISTS_PREFIX + id;
        }
        int index = random.nextInt(playlist.getTracks().size());
        Song song = playlist.getTracks().get(index).getSong();
        redirect.addAttribute(TITLE, song.getTitle());
        redirect.addAttribute(ARTIST, song.getArtist());
        return "redirect:/audio";
    }

    @GetMapping("/playlists/{id}/edit")
    public String editPlaylist(@PathVariable long id, Model model) {
        model.addAttribute("form", new PlaylistForm(music.playlist(id)));
        model.addAttribute("playlistId", id);
        model.addAttribute(ACTIVE_TAB, PLAYLISTS);
        return PLAYLIST_FORM;
    }

    @PostMapping("/playlists/{id}")
    public String updatePlaylist(@PathVariable long id, @Valid @ModelAttribute("form") PlaylistForm form,
                                 BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            model.addAttribute("playlistId", id);
            model.addAttribute(ACTIVE_TAB, PLAYLISTS);
            return PLAYLIST_FORM;
        }
        Playlist playlist = music.playlist(id);
        playlist.update(form.getName().trim(), clean(form.getDescription()), clean(form.getActivityTag()),
                Playlist.validCover(form.getCoverVariant()));
        music.savePlaylist(playlist);
        redirect.addFlashAttribute(NOTICE, "Playlist berhasil diperbarui.");
        return REDIRECT_PLAYLISTS_PREFIX + id;
    }

    @PostMapping("/playlists/{id}/delete")
    public String deletePlaylist(@PathVariable long id, RedirectAttributes redirect) {
        music.deletePlaylist(id);
        redirect.addFlashAttribute(NOTICE, "Playlist berhasil dihapus.");
        return "redirect:/playlists";
    }

    @PostMapping("/playlists/{id}/tracks")
    public String addTrack(@PathVariable long id, @RequestParam long songId, RedirectAttributes redirect) {
        music.addSong(id, songId);
        redirect.addFlashAttribute(NOTICE, "Lagu ditambahkan ke playlist.");
        return REDIRECT_PLAYLISTS_PREFIX + id;
    }

    @PostMapping("/playlists/{id}/tracks/{songId}/remove")
    public String removeTrack(@PathVariable long id, @PathVariable long songId, RedirectAttributes redirect) {
        music.removeSong(id, songId);
        redirect.addFlashAttribute(NOTICE, "Lagu dihapus dari playlist.");
        return REDIRECT_PLAYLISTS_PREFIX + id;
    }

    @PostMapping("/playlists/{id}/tracks/{songId}/move/{direction}")
    public String moveTrack(@PathVariable long id, @PathVariable long songId,
                            @PathVariable String direction, RedirectAttributes redirect) {
        if (!"up".equals(direction) && !"down".equals(direction)) {
            throw new IllegalArgumentException("Arah pemindahan tidak valid.");
        }
        music.moveSong(id, songId, "up".equals(direction) ? -1 : 1);
        return REDIRECT_PLAYLISTS_PREFIX + id;
    }

    @GetMapping("/journal")
    public String journal(Model model) {
        model.addAttribute("journals", music.journals());
        model.addAttribute(ACTIVE_TAB, JOURNAL);
        return JOURNAL;
    }

    @GetMapping("/journal/new")
    public String newJournal(Model model) {
        addJournalFormOptions(model);
        model.addAttribute("form", new JournalForm());
        model.addAttribute(ACTIVE_TAB, JOURNAL);
        return JOURNAL_FORM;
    }

    @PostMapping("/journal")
    public String createJournal(@Valid @ModelAttribute("form") JournalForm form, BindingResult result,
                                Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addJournalFormOptions(model);
            model.addAttribute(ACTIVE_TAB, JOURNAL);
            return JOURNAL_FORM;
        }
        music.saveJournal(new ActivityJournal(form.getActivityLabel().trim(), form.getEnergyLevel(), form.getNote().trim(),
                linkedSong(form.getLinkedSongId()), form.getEntryDate()));
        redirect.addFlashAttribute(NOTICE, "Jejak aktivitas berhasil disimpan.");
        return REDIRECT_JOURNAL;
    }

    @GetMapping("/journal/{id}/edit")
    public String editJournal(@PathVariable long id, Model model) {
        addJournalFormOptions(model);
        model.addAttribute("form", new JournalForm(music.journal(id)));
        model.addAttribute("journalId", id);
        model.addAttribute(ACTIVE_TAB, JOURNAL);
        return JOURNAL_FORM;
    }

    @PostMapping("/journal/{id}")
    public String updateJournal(@PathVariable long id, @Valid @ModelAttribute("form") JournalForm form,
                                BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addJournalFormOptions(model);
            model.addAttribute("journalId", id);
            model.addAttribute(ACTIVE_TAB, JOURNAL);
            return JOURNAL_FORM;
        }
        ActivityJournal journal = music.journal(id);
        journal.update(form.getActivityLabel().trim(), form.getEnergyLevel(), form.getNote().trim(),
                linkedSong(form.getLinkedSongId()), form.getEntryDate());
        music.saveJournal(journal);
        redirect.addFlashAttribute(NOTICE, "Jejak aktivitas berhasil diperbarui.");
        return REDIRECT_JOURNAL;
    }

    @PostMapping("/journal/{id}/delete")
    public String deleteJournal(@PathVariable long id, RedirectAttributes redirect) {
        music.deleteJournal(id);
        redirect.addFlashAttribute(NOTICE, "Entri jurnal berhasil dihapus.");
        return REDIRECT_JOURNAL;
    }

    @GetMapping("/insights")
    public String insights(Model model) {
        model.addAttribute(INSIGHTS, music.insights());
        model.addAttribute(ACTIVE_TAB, INSIGHTS);
        return INSIGHTS;
    }

    @GetMapping("/recent")
    public String recentlyPlayed(Model model, Authentication authentication) {
        String username = authentication == null ? "" : authentication.getName();
        List<PlayEvent> plays = username.isBlank() ? List.of() : history.recent(username, 40);
        model.addAttribute("plays", plays);
        model.addAttribute("playCount", username.isBlank() ? 0 : history.countForUser(username));
        model.addAttribute(ACTIVE_TAB, "recent");
        return "recent";
    }

    @GetMapping("/ai")
    public String aiPage(@RequestParam(required = false) String activity, Model model) {
        Activity activityPreset = resolveActivity(activity);
        model.addAttribute(ACTIVE_TAB, "ai");
        model.addAttribute("mode", RECOMMEND);
        model.addAttribute("activity", activityPreset == null ? "" : activityPreset.getSlug());
        model.addAttribute("activityPreset", activityPreset);
        model.addAttribute(PROMPT, activityPreset == null ? "" : activityPreset.getPrompt());
        model.addAttribute(ACTIVITIES, Activity.values());
        return "ai";
    }

    @PostMapping("/ai")
    public String askAi(@RequestParam String mode, @RequestParam String prompt, Model model) {
        model.addAttribute(ACTIVE_TAB, "ai");
        model.addAttribute("mode", mode);
        model.addAttribute(PROMPT, prompt);
        model.addAttribute(ACTIVITIES, Activity.values());
        model.addAttribute("activityPreset", recommendations.resolveActivity(prompt).orElse(null));
        model.addAttribute("activity", recommendations.resolveActivity(prompt).map(Activity::getSlug).orElse(""));
        if (!List.of(RECOMMEND, PLAYLIST, THEME).contains(mode)) {
            model.addAttribute(ERROR, "Mode AI tidak dikenal.");
            return "ai";
        }
        if (prompt.isBlank()) {
            model.addAttribute(ERROR, "Tulis permintaan atau aktivitas terlebih dahulu.");
            return "ai";
        }
        if (PLAYLIST.equals(mode)) {
            try {
                GeneratedPlaylistDraft draft = gemini.generatePlaylistDraft(prompt.trim(), 6, music.songs());
                model.addAttribute("generatedDraft", draft);
                model.addAttribute("draft", draft);
            } catch (IllegalStateException exception) {
                model.addAttribute(ERROR, exception.getMessage());
            } catch (RestClientException exception) {
                model.addAttribute(ERROR, geminiError(exception));
            }
            return "ai";
        }
        try {
            model.addAttribute("answer", gemini.answer(RECOMMEND, prompt.trim(), music.songs()));
        } catch (IllegalStateException exception) {
            model.addAttribute(ERROR, exception.getMessage());
        } catch (RestClientException exception) {
            model.addAttribute(ERROR, geminiError(exception));
        }
        return "ai";
    }

    @PostMapping("/ai/save")
    public String saveGeneratedPlaylist(
            @SessionAttribute(name = "generatedDraft", required = false) GeneratedPlaylistDraft draft,
            SessionStatus sessionStatus, RedirectAttributes redirect) {
        if (draft == null || draft.tracks() == null || draft.tracks().isEmpty()) {
            throw new IllegalArgumentException("Rancangan playlist tidak tersedia atau sudah kedaluwarsa.");
        }
        Playlist saved = music.saveGeneratedPlaylist(draft);
        sessionStatus.setComplete();
        redirect.addFlashAttribute(NOTICE, "Playlist hasil kurasi AI berhasil disimpan.");
        return REDIRECT_PLAYLISTS_PREFIX + saved.getId();
    }

    @PostMapping("/ai/soundscape")
    public String composeSoundscape(@RequestParam String prompt, Model model) {
        model.addAttribute(ACTIVE_TAB, "ai");
        model.addAttribute("mode", RECOMMEND);
        model.addAttribute(PROMPT, "");
        model.addAttribute(ACTIVITIES, Activity.values());
        if (prompt.isBlank()) {
            model.addAttribute(SOUNDSCAPE_ERROR, "Masukkan aktivitas untuk membuat soundscape.");
            return "ai";
        }
        try {
            SoundscapeBlueprint blueprint = gemini.composeSoundscape(prompt.trim());
            model.addAttribute("soundscapeBlueprint", blueprint);
            model.addAttribute("soundscapeJson", objectMapper.writeValueAsString(blueprint));
        } catch (IllegalStateException exception) {
            model.addAttribute(SOUNDSCAPE_ERROR, exception.getMessage());
        } catch (RestClientException exception) {
            model.addAttribute(SOUNDSCAPE_ERROR, geminiError(exception));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Gagal menyiapkan soundscape untuk pemutar.", exception);
        }
        return "ai";
    }

    @GetMapping("/theme")
    public String themePage(Model model) {
        model.addAttribute(ACTIVE_TAB, THEME);
        model.addAttribute("mode", THEME);
        model.addAttribute(PROMPT, "");
        return THEME;
    }

    @GetMapping("/audio")
    public String audioPage(@RequestParam(required = false) String title,
                            @RequestParam(required = false) String artist, Model model) {
        model.addAttribute(ACTIVE_TAB, "audio");
        model.addAttribute(SONGS, music.songs());
        model.addAttribute(TITLE, title);
        model.addAttribute(ARTIST, artist);
        if (title != null && !title.isBlank()) {
            try {
                model.addAttribute("preview", audio.findPreview(title.trim(), artist == null ? "" : artist.trim()));
            } catch (org.springframework.web.client.RestClientException exception) {
                model.addAttribute("previewError",
                        "Pratinjau audio tidak dapat dimuat. Pemutar YouTube tetap bisa digunakan.");
            }
            String artistName = artist == null ? "" : artist.trim();
            try {
                model.addAttribute("videos", audio.findVideos(title.trim(), artistName));
            } catch (org.springframework.web.client.RestClientException exception) {
                model.addAttribute("videos", new VideoSearch(List.of(),
                        "Pencarian video gagal dimuat. Periksa koneksi internet lalu coba lagi."));
            }
        }
        return "audio";
    }

    @PostMapping("/theme")
    public String explainTheme(@RequestParam String title, @RequestParam String artist,
                               @RequestParam(required = false) String genre, Model model) {
        String prompt = "Jelaskan tema lagu \"" + title.trim() + "\" oleh " + artist.trim()
                + (genre == null || genre.isBlank() ? "" : " dengan genre " + genre.trim()) + ".";
        model.addAttribute(ACTIVE_TAB, THEME);
        model.addAttribute(TITLE, title);
        model.addAttribute(ARTIST, artist);
        model.addAttribute("genre", genre);
        if (title.isBlank() || artist.isBlank()) {
            model.addAttribute(ERROR, "Judul lagu dan nama artis wajib diisi.");
        } else {
            try {
                model.addAttribute("answer", gemini.answer(THEME, prompt, music.songs()));
            } catch (IllegalStateException exception) {
                model.addAttribute(ERROR, exception.getMessage());
            } catch (RestClientException exception) {
                model.addAttribute(ERROR, geminiError(exception));
            }
        }
        return THEME;
    }

    @ExceptionHandler(DomainNotFoundException.class)
    public String notFound(DomainNotFoundException exception, Model model) {
        model.addAttribute("message", exception.getMessage());
        model.addAttribute(ACTIVE_TAB, "");
        return "not-found";
    }

    private List<Playlist> popularPlaylists(List<Playlist> playlists) {
        return playlists.stream()
                .sorted(Comparator.comparingInt((Playlist playlist) -> playlist.getTracks().size()).reversed()
                        .thenComparing(Playlist::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(4)
                .toList();
    }

    private Song linkedSong(Long id) {
        return id == null ? null : music.song(id);
    }

    private Activity resolveActivity(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase();
        return switch (value) {
            case "belajar", "study", "fokus", "focus" -> Activity.STUDY;
            case "olahraga", "workout", "gym", "lari" -> Activity.WORKOUT;
            case "perjalanan", "travel", "road trip" -> Activity.TRAVEL;
            case "memasak", "masak", "cooking" -> Activity.COOKING;
            case "tidur", "sleep" -> Activity.SLEEP;
            case "berkumpul", "nongkrong", "gathering" -> Activity.GATHERING;
            default -> Activity.fromSlug(value).orElse(recommendations.resolveActivity(value).orElse(null));
        };
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }

    static String geminiError(RestClientException exception) {
        if (exception instanceof RestClientResponseException responseException) {
            int status = responseException.getStatusCode().value();
            return switch (status) {
                case 400 -> "Gemini menolak permintaan (HTTP 400). Periksa isi permintaan, API key, dan nama model (GEMINI_MODEL).";
                case 401 -> "API key Gemini tidak valid atau tidak diotorisasi (HTTP 401).";
                case 403 -> "Akses Gemini ditolak (HTTP 403). Periksa izin API dan pembatasan pada key.";
                case 404 -> "Model tidak ditemukan (HTTP 404). Periksa pengaturan GEMINI_MODEL.";
                case 429 -> "Kuota atau batas permintaan Gemini tercapai (HTTP 429).";
                default -> "Gemini mengembalikan error HTTP " + status + ". Periksa izin API dan kuota.";
            };
        }
        return "Gemini tidak dapat dihubungi. Periksa koneksi internet dan coba lagi.";
    }

    private void addJournalFormOptions(Model model) {
        model.addAttribute(SONGS, music.songs());
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
