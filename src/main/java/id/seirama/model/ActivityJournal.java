package id.seirama.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class ActivityJournal {
    private final Long id;
    private String activityLabel;
    private int energyLevel;
    private String note;
    private Song linkedSong;
    private LocalDate entryDate;
    private final LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public ActivityJournal(String activityLabel, int energyLevel, String note, Song linkedSong, LocalDate entryDate) {
        this(null, activityLabel, energyLevel, note, linkedSong, entryDate,
                new Timestamps(LocalDateTime.now(), LocalDateTime.now()));
    }

    public ActivityJournal(Long id, String activityLabel, int energyLevel, String note, Song linkedSong,
                       LocalDate entryDate, Timestamps timestamps) {
        this.id = id;
        this.activityLabel = activityLabel;
        this.energyLevel = energyLevel;
        this.note = note;
        this.linkedSong = linkedSong;
        this.entryDate = entryDate;
        this.createdAt = timestamps.createdAt();
        this.updatedAt = timestamps.updatedAt();
    }

    public void update(String activityLabel, int energyLevel, String note, Song linkedSong, LocalDate entryDate) {
        this.activityLabel = activityLabel;
        this.energyLevel = energyLevel;
        this.note = note;
        this.linkedSong = linkedSong;
        this.entryDate = entryDate;
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getActivityLabel() { return activityLabel; }
    public int getEnergyLevel() { return energyLevel; }
    public String getNote() { return note; }
    public Song getLinkedSong() { return linkedSong; }
    public LocalDate getEntryDate() { return entryDate; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
