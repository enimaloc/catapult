package fr.enimaloc.catapult.service.enrichment.chess;

import java.time.Instant;

/**
 * A finished Chess.com game of a monthly archive, seen from the player: when it ended, its time class as the stats
 * name it ({@code rapid}, {@code blitz}, {@code bullet}, {@code daily}, {@code daily960}; another variant by its
 * rules, {@code crazyhouse}...), their colour, the opponent's name and rating, the result ({@code win}, {@code loss}
 * or {@code draw}), their rating after the game and whether the game was rated (an unrated one moves no rating).
 */
public record ChesscomFinishedGame(String url, Instant endTime, String timeClass, String color, String opponent,
                                   Integer opponentRating, String result, Integer ratingAfter, boolean rated) {
}
