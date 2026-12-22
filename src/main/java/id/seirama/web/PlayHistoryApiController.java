package id.seirama.web;

import id.seirama.usecase.PlayHistoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint kecil untuk mencatat pemutaran nyata dari mini-player.
 * Dipanggil oleh JavaScript dengan CSRF token sehingga tetap aman.
 */
@RestController
public class PlayHistoryApiController {
    private final PlayHistoryService history;

    public PlayHistoryApiController(PlayHistoryService history) {
        this.history = history;
    }

    @PostMapping("/api/plays")
    @ResponseBody
    public ResponseEntity<Void> recordPlay(@RequestParam String title,
                                       @RequestParam(required = false) String artist,
                                       @RequestParam(defaultValue = "audio") String kind,
                                       Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(401).build();
        }
        try {
            history.recordPlay(authentication.getName(), title, artist, kind);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().build();
        }
    }
}
