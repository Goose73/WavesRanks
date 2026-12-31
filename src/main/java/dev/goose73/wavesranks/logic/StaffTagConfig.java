package dev.goose73.wavesranks.logic;

/** One resolved staff-tag setting (config.yml value, falling back to the StaffTag defaults). */
public record StaffTagConfig(StaffTag tag, String label, String hex, int priority, String group) {
}
