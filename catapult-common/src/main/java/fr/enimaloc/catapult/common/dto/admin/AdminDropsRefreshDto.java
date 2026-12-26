package fr.enimaloc.catapult.common.dto.admin;

/** An on-demand drops refresh: {@code count} campaigns read, or the {@code error} (the last list kept); then the state. */
public record AdminDropsRefreshDto(boolean ok, int count, String error, AdminDropsDto state) {}
