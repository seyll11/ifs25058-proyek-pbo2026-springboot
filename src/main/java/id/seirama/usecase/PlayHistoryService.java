package id.seirama.usecase;

import id.seirama.domain.port.PlayHistoryPort;
import id.seirama.model.PlayEvent;
import id.seirama.usecase.dto.DailyCount;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service riwayat pemutaran. Mencatat aktivitas nyata dari mini-player,
 * lalu menyajikannya untuk Recently Played dan grafik admin.
 */
public class PlayHistoryService {
    private static final List<String> VALID_KINDS = List.of("audio", "video");
    private final PlayHistoryPort history;

    public PlayHistoryService(PlayHistoryPort history) {
        this.history = history;
    }

    public PlayEvent recordPlay(String username, String title, String artist, String kind) {
        String safeUser = clean(username, 40);
        String safeTitle = clean(title, 160);
        String safeArtist = clean(artist, 160);
        String safeKind = VALID_KINDS.contains(kind) ? kind : "audio";
        if (safeUser == null || safeTitle == null) {
            throw new IllegalArgumentException("Data pemutaran tidak lengkap.");
        }
        return history.save(new PlayEvent(safeUser, safeTitle, safeArtist, safeKind));
    }

    public List<PlayEvent> recent(String username, int limit) {
        if (username == null || username.isBlank()) {
            return List.of();
        }
        return history.findRecentByUsername(username, limit);
    }

    public List<PlayEvent> recentAll(int limit) {
        return history.findRecent(limit);
    }

    public long count() {
        return history.count();
    }

    public long countForUser(String username) {
        return username == null ? 0 : history.countByUsername(username);
    }

    public void deleteForUser(String username) {
        history.deleteByUsername(username);
    }

    /**
     * Menghasilkan 7 titik aktivitas harian terakhir (termasuk hari ini).
     */
    public List<DailyCount> lastSevenDays() {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(6);
        Map<LocalDate, Long> grouped = history.findPlayedSince(start.atStartOfDay()).stream()
                .collect(Collectors.groupingBy(event -> event.getPlayedAt().toLocalDate(),
                        Collectors.counting()));
        List<DailyCount> days = new ArrayList<>();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("EEE", Locale.forLanguageTag("id-ID"));
        long max = grouped.values().stream().mapToLong(Long::longValue).max().orElse(0);
        for (int offset = 0; offset < 7; offset++) {
            LocalDate date = start.plusDays(offset);
            long count = grouped.getOrDefault(date, 0L);
            int percent = max == 0 ? 0 : (int) Math.round(count * 100.0 / max);
            days.add(new DailyCount(date, capitalize(formatter.format(date)), count, percent));
        }
        return days;
    }

    public Map<String, Long> playsByUser(int limit) {
        return history.findRecent(Math.max(limit, 1)).stream()
                .collect(Collectors.groupingBy(PlayEvent::getUsername, Collectors.counting()));
    }

    private String clean(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private String capitalize(String value) {
        return value == null || value.isBlank() ? value
                : value.substring(0, 1).toUpperCase() + value.substring(1);
    }
}
