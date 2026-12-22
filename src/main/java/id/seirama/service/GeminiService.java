package id.seirama.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.seirama.model.Playlist;
import id.seirama.model.Song;
import id.seirama.usecase.dto.GeneratedPlaylistDraft;
import id.seirama.usecase.dto.SoundscapeBlueprint;
import id.seirama.usecase.port.MusicAiPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import java.util.List;
import java.util.Map;

@Service
public class GeminiService implements MusicAiPort {
    private static final String CONTENT = "content";
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;
    static final int THINKING_HEADROOM = 2048;
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(GeminiService.class);

    public GeminiService(RestClient.Builder builder, ObjectMapper objectMapper,
                         @Value("${seirama.gemini.api-key:}") String apiKey,
                         @Value("${seirama.gemini.model:gemini-3.8-flash}") String model) {
        this.restClient = builder.baseUrl("https://generativelanguage.googleapis.com").build();
        this.objectMapper = objectMapper;
        // Bersihkan spasi/baris baru tak sengaja dan awalan "models/" agar nilai dari Render tetap valid.
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        String cleanModel = model == null ? "" : model.trim();
        if (cleanModel.startsWith("models/")) cleanModel = cleanModel.substring("models/".length());
        this.model = cleanModel;
    }

    @Override
    public String answer(String mode, String prompt, List<Song> songs) {
        String context = libraryContext(songs);
        String instruction = switch (mode) {
            case "theme" -> "Jelaskan tema, suasana emosional, motif, dan konteks mendengarkan lagu/permintaan pengguna. Hindari mengutip lirik.";
            default -> "Bertindaklah sebagai kurator musik dan buat tepat 8 rekomendasi lagu nyata yang sesuai dengan aktivitas/permintaan. "
                    + "Jangan membatasi rekomendasi pada koleksi pengguna: jika ada lagu koleksi yang relevan, pilih paling banyak 2; "
                    + "pilih setidaknya 6 lagu baru yang belum ada di koleksi. Jika koleksi kosong atau tidak ada lagu yang cocok, "
                    + "rekomendasikan 8 lagu baru. Jangan mengulang lagu atau artis; variasikan genre, era, dan negara sesuai konteks "
                    + "(ikuti permintaan jika pengguna menentukan genre atau wilayah tertentu). Jangan mengarang judul atau artis. "
                    + "Untuk setiap lagu tulis judul — artis, tandai 'Dari koleksi' atau 'Lagu baru', lalu beri satu alasan singkat.";
        };
        return generate(instruction + "\n\nKonteks koleksi:\n" + context
                + "\n\nPermintaan pengguna:\n" + prompt, false, "recommend".equals(mode) ? 768 : 512);
    }

    @Override
    public GeneratedPlaylistDraft generatePlaylistDraft(String prompt, int requestedCount, List<Song> songs) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Fitur AI belum aktif. Atur GEMINI_API_KEY sebelum menjalankan aplikasi.");
        }
        int count = Math.max(4, Math.min(12, requestedCount));
        String promptText = "Anda adalah kurator playlist Seirama. Jawab hanya JSON valid dalam Bahasa Indonesia. "
                + "Buat playlist berisi tepat " + count + " lagu yang nyata dan cocok untuk tema: " + prompt + ". "
                + "Jangan membatasi playlist pada koleksi: gunakan paling banyak 2 lagu koleksi yang benar-benar cocok "
                + "dan isi setidaknya " + Math.max(0, count - 2) + " lagu baru yang nyata dan belum ada di koleksi. "
                + "Jika tidak ada lagu koleksi yang cocok, isi semuanya dengan lagu baru. Hindari lagu/artis berulang "
                + "dan variasikan genre atau era sesuai tema. Jangan mengarang lagu. "
                + "Bentuk JSON: {\"name\":\"...\",\"description\":\"...\",\"activityTag\":\"...\","
                + "\"coverVariant\":\"focus|rain|morning\",\"tracks\":[{\"source\":\"library|new\","
                + "\"songId\":1,\"title\":\"...\",\"artist\":\"...\",\"genre\":\"...\","
                + "\"releaseYear\":2024,\"reason\":\"...\"}]}. "
                + "Koleksi pengguna: " + libraryContext(songs);
        String json = generate(promptText, true, 2048);
        GeneratedPlaylistDraft draft;
        try {
            draft = objectMapper.readValue(json, GeneratedPlaylistDraft.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("AI mengirim rancangan playlist dengan format yang tidak valid.", exception);
        }
        validateDraft(draft);
        var libraryIds = songs.stream().map(Song::getId).collect(java.util.stream.Collectors.toSet());
        List<GeneratedPlaylistDraft.Track> tracks = draft.tracks().stream()
                .map(track -> sanitizeTrack(track, libraryIds))
                .toList();
        return new GeneratedPlaylistDraft(draft.name().trim(),
                trimOr(draft.description(), ""),
                draft.activityTag() == null ? prompt : draft.activityTag().trim(),
                Playlist.validCover(draft.coverVariant()), tracks);
    }

    private void validateDraft(GeneratedPlaylistDraft draft) {
        if (draft == null || isBlank(draft.name()) || draft.tracks() == null || draft.tracks().isEmpty()) {
            throw new IllegalStateException("AI tidak menghasilkan playlist yang berisi lagu.");
        }
        if (longer(draft.name(), 160) || longer(draft.description(), 1000)
                || longer(draft.activityTag(), 80) || draft.tracks().size() > 12) {
            throw new IllegalStateException("Rancangan playlist AI melebihi batas data yang dapat disimpan.");
        }
    }

    private GeneratedPlaylistDraft.Track sanitizeTrack(GeneratedPlaylistDraft.Track track,
                                                       java.util.Set<Long> libraryIds) {
        if (isBlank(track.title()) || isBlank(track.artist())) {
            throw new IllegalStateException("AI menghasilkan lagu tanpa judul atau artis.");
        }
        if (longer(track.title(), 160) || longer(track.artist(), 160)
                || longer(track.genre(), 80) || longer(track.reason(), 500)) {
            throw new IllegalStateException("Data lagu dalam rancangan playlist AI terlalu panjang.");
        }
        boolean inLibrary = "library".equals(track.source()) && track.songId() != null
                && libraryIds.contains(track.songId());
        return new GeneratedPlaylistDraft.Track(inLibrary ? "library" : "new",
                inLibrary ? track.songId() : null, track.title().trim(), track.artist().trim(),
                isBlank(track.genre()) ? "Pop" : track.genre().trim(),
                validYear(track.releaseYear()),
                trimOr(track.reason(), ""));
    }

    private static int validYear(Integer year) {
        return year == null || year < 1900 || year > 2030 ? 2020 : year;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean longer(String value, int max) {
        return value != null && value.length() > max;
    }

    private static String trimOr(String value, String fallback) {
        return value == null ? fallback : value.trim();
    }

    @Override
    public SoundscapeBlueprint composeSoundscape(String prompt) {
        String instruction = "Buat blueprint soundscape instrumental yang menenangkan untuk aktivitas: " + prompt
                + ". Jawab hanya JSON valid berbentuk {\"title\":\"...\",\"activityDescription\":\"...\","
                + "\"bpm\":76,\"waveform\":\"sine|triangle|warm-pad\",\"scaleName\":\"...\","
                + "\"chords\":[{\"name\":\"...\",\"frequencies\":[220,277,330],"
                + "\"melodyFrequencies\":[440,494,0,392]}]}. Gunakan 4 chord, "
                + "frekuensi fundamental 80-900 Hz dan nada melodi 100-1200 Hz.";
        String json = generate(instruction, true, 768);
        SoundscapeBlueprint blueprint;
        try {
            blueprint = objectMapper.readValue(json, SoundscapeBlueprint.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("AI mengirim blueprint soundscape dengan format yang tidak valid.", exception);
        }
        if (blueprint == null || blueprint.title() == null || blueprint.title().isBlank()
                || blueprint.chords() == null || blueprint.chords().isEmpty() || blueprint.chords().size() > 8) {
            throw new IllegalStateException("AI tidak menghasilkan komposisi soundscape yang dapat diputar.");
        }
        List<SoundscapeBlueprint.Chord> chords = blueprint.chords().stream().map(chord -> {
            if (chord.frequencies() == null || chord.frequencies().isEmpty()) {
                throw new IllegalStateException("Blueprint soundscape memiliki chord tanpa frekuensi.");
            }
            List<Double> frequencies = bounded(chord.frequencies(), 35, 2000);
            if (frequencies.isEmpty()) throw new IllegalStateException("Frekuensi chord soundscape berada di luar rentang.");
            return new SoundscapeBlueprint.Chord(chord.name() == null ? "" : chord.name(), frequencies,
                    chord.melodyFrequencies() == null ? List.of() : bounded(chord.melodyFrequencies(), 60, 3000));
        }).toList();
        return new SoundscapeBlueprint(blueprint.title().trim(),
                blueprint.activityDescription() == null ? "" : blueprint.activityDescription().trim(),
                Math.max(54, Math.min(140, blueprint.bpm())),
                List.of("sine", "triangle", "warm-pad").contains(blueprint.waveform())
                        ? blueprint.waveform() : "sine",
                blueprint.scaleName() == null ? "" : blueprint.scaleName().trim(), chords);
    }

    private List<Double> bounded(List<Double> frequencies, double minimum, double maximum) {
        return frequencies.stream().filter(value -> value != null && Double.isFinite(value)
                && value >= minimum && value <= maximum).limit(8).toList();
    }

    private String libraryContext(List<Song> songs) {
        return songs.isEmpty() ? "Koleksi lagu pengguna masih kosong."
                : songs.stream().limit(80)
                .map(song -> "ID:" + song.getId() + " " + song.getTitle() + " — " + song.getArtist()
                        + " (" + song.getGenre() + ", " + song.getReleaseYear() + ")")
                .reduce((left, right) -> left + "; " + right).orElse("");
    }

    private String generate(String prompt, boolean json, int maxOutputTokens) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Fitur AI belum aktif. Atur GEMINI_API_KEY sebelum menjalankan aplikasi.");
        }
        Map<String, Object> request = new java.util.LinkedHashMap<>();
        request.put("model", model);
        // Model Gemini memakai sebagian token untuk "berpikir"; beri ruang tambahan agar jawaban tidak terpotong.
        request.put("max_tokens", maxOutputTokens + THINKING_HEADROOM);
        request.put("reasoning_effort", "low");
        request.put("messages", List.of(
                Map.of("role", "system", CONTENT, "Anda adalah kurator musik Seirama. Jawab dalam Bahasa Indonesia."),
                Map.of("role", "user", CONTENT, prompt)));
        Map<?, ?> response;
        try {
            response = restClient.post()
                    .uri("/v1beta/openai/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(Map.class);
        } catch (org.springframework.web.client.RestClientResponseException exception) {
            // Catat alasan asli dari Google di Logs Render (isi respons tidak memuat API key).
            LOGGER.warn("Gemini HTTP {} untuk model '{}': {}", exception.getStatusCode().value(), model,
                    exception.getResponseBodyAsString());
            throw exception;
        }
        String text = extractText(response);
        return json ? stripFence(text) : text;
    }

    private String stripFence(String text) {
        String t = text.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            int lastFence = t.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) t = t.substring(firstNewline + 1, lastFence).trim();
        }
        return t;
    }

    private String extractText(Map<?, ?> response) {
        if (response == null) throw new IllegalStateException("Gemini tidak mengembalikan respons.");
        if (!(response.get("choices") instanceof List<?> choices) || choices.isEmpty()
                || !(choices.get(0) instanceof Map<?, ?> choice)
                || !(choice.get("message") instanceof Map<?, ?> message)
                || !(message.get(CONTENT) instanceof String text) || text.isBlank()) {
            throw new IllegalStateException("Respons Gemini tidak berisi jawaban yang dapat ditampilkan.");
        }
        return text;
    }

}