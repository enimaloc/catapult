package fr.enimaloc.catapult.service.enrichment.chess;

import java.time.Instant;

/**
 * A finished Lichess game, seen from the player: its id, when it was created and its last move, its speed
 * ({@code bullet}, {@code blitz}, {@code rapid}, {@code classical}, {@code correspondence}...), their colour, the
 * opponent's name and rating (null for an engine or an anonymous player), the winning colour (null for a draw) and
 * the player's rating change (null when not rated).
 */
public record LichessGame(String id, Instant createdAt, Instant lastMoveAt, String speed, String color,
                          String opponent, Integer opponentRating, String winner, Integer ratingDiff) {
}
