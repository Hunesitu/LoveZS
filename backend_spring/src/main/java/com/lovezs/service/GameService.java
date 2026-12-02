package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.Args;
import com.lovezs.dto.Views;
import com.lovezs.entity.GameGuess;
import com.lovezs.entity.GameRoom;
import com.lovezs.entity.UserEntity;
import com.lovezs.repository.GameGuessRepository;
import com.lovezs.repository.GameRoomRepository;
import com.lovezs.repository.UserRepository;
import com.lovezs.security.AuthUser;
import com.lovezs.service.game.ComputerBrain;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class GameService {

    private static final List<String> ACTIVE_STATUSES = List.of("waiting", "setup", "playing");
    private static final int MATCH_TTL_MINUTES = 15;
    private static final int MAX_GUESSES_PER_SIDE = 200;

    private final GameRoomRepository roomRepository;
    private final GameGuessRepository guessRepository;
    private final UserRepository userRepository;
    private final Views views;

    // ---------------------------------------------------------------- stats

    public Map<String, Object> stats(AuthUser user) {
        List<GameRoom> finished = roomRepository.findFinishedRooms(user.getId());
        List<GameRoom> pve = finished.stream().filter(r -> "pve".equals(r.getMode())).toList();
        List<GameRoom> pvp = finished.stream().filter(r -> "pvp".equals(r.getMode())).toList();

        List<GameRoom> recentRooms = new ArrayList<>(finished);
        recentRooms.sort(Comparator.comparing(GameRoom::getCreatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        List<Map<String, Object>> recent = new ArrayList<>();
        for (GameRoom room : recentRooms.subList(0, Math.min(8, recentRooms.size()))) {
            Integer side = room.sideOf(user.getId());
            Integer opponentId = side != null && side == 1 ? room.getPlayer2Id() : room.getPlayer1Id();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", room.getId());
            item.put("mode", room.getMode());
            item.put("i_won", side != null && Objects.equals(room.getWinnerSide(), side));
            item.put("opponent", room.isPve() ? "电脑" : username(opponentId));
            item.put("my_guesses", side == null ? 0 : guessRepository.countByRoomIdAndSide(room.getId(), side));
            item.put("finished_at", Views.iso(room.getFinishedAt()));
            recent.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pve", summarize(pve, user.getId()));
        data.put("pvp", summarize(pvp, user.getId()));
        data.put("recent", recent);
        return data;
    }

    private Map<String, Object> summarize(List<GameRoom> rooms, Integer userId) {
        int wins = 0;
        int losses = 0;
        Integer best = null;
        for (GameRoom room : rooms) {
            Integer side = room.sideOf(userId);
            if (side == null || room.getWinnerSide() == null) {
                continue;
            }
            if (Objects.equals(room.getWinnerSide(), side)) {
                wins++;
                long count = guessRepository.countByRoomIdAndSide(room.getId(), side);
                best = best == null ? (int) count : Math.min(best, (int) count);
            } else {
                losses++;
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("wins", wins);
        m.put("losses", losses);
        m.put("total", wins + losses);
        m.put("best_guesses", best);
        return m;
    }

    // ---------------------------------------------------------------- rooms

    @Transactional
    public Map<String, Object> startPve(Map<String, Object> body, AuthUser user) {
        if (activeRoom(user) != null) {
            throw ApiException.conflict("你还有一局未结束，请先结束或取消");
        }
        String secret = Args.str(body, "secret");
        if (secret != null) {
            secret = secret.trim();
            if (!ComputerBrain.isValidNumber(secret)) {
                throw ApiException.badRequest("秘密数字必须是 4 位数字（0000-9999）");
            }
        }
        String difficulty = Args.strOr(body, "", "difficulty").trim().toLowerCase(Locale.ROOT);
        if (!ComputerBrain.isValidDifficulty(difficulty)) {
            difficulty = ComputerBrain.DEFAULT_DIFFICULTY;
        }
        Instant now = Instant.now();
        GameRoom room = new GameRoom();
        room.setMode("pve");
        room.setStatus("setup");
        room.setDifficulty(difficulty);
        room.setPlayer1Id(user.getId());
        room.setP1Secret("");
        room.setP2Secret(ComputerBrain.randomNumber());
        room.setTurn(1);
        room.setCreatedAt(now);
        room.setUpdatedAt(now);
        if (secret != null && !secret.isEmpty()) {
            room.setP1Secret(secret);
            room.setStatus("playing");
            room.setStartedAt(now);
        }
        roomRepository.save(room);
        return Map.of("room", serialize(room, user));
    }

    @Transactional
    public Map<String, Object> matchPvp(AuthUser user) {
        GameRoom active = activeRoom(user);
        if (active != null) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("room", serialize(active, user));
            data.put("matched", !"waiting".equals(active.getStatus()));
            return withMessage(data, "你已有一局进行中的对局");
        }
        Instant now = Instant.now();
        Instant cutoff = now.minus(MATCH_TTL_MINUTES, ChronoUnit.MINUTES);
        roomRepository.cancelExpiredWaiting(cutoff, now);
        Optional<GameRoom> waiting = roomRepository.findWaitingRoomForUpdate(cutoff, user.getId());
        if (waiting.isPresent()) {
            GameRoom room = waiting.get();
            room.setPlayer2Id(user.getId());
            room.setStatus("setup");
            room.setUpdatedAt(now);
            roomRepository.save(room);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("room", serialize(room, user));
            data.put("matched", true);
            return withMessage(data, "匹配成功，开始设置数字");
        }
        GameRoom room = new GameRoom();
        room.setMode("pvp");
        room.setStatus("waiting");
        room.setDifficulty(ComputerBrain.DEFAULT_DIFFICULTY);
        room.setPlayer1Id(user.getId());
        room.setP1Secret("");
        room.setP2Secret("");
        room.setTurn(1);
        room.setCreatedAt(now);
        room.setUpdatedAt(now);
        roomRepository.save(room);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("room", serialize(room, user));
        data.put("matched", false);
        return withMessage(data, "正在等待对手加入");
    }

    public Map<String, Object> currentRoom(AuthUser user) {
        GameRoom room = activeRoom(user);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("room", room == null ? null : serialize(room, user));
        return data;
    }

    public Map<String, Object> roomDetail(Long id, AuthUser user) {
        GameRoom room = roomRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("对局不存在"));
        if (room.sideOf(user.getId()) == null) {
            throw ApiException.forbidden("无权访问该对局");
        }
        return Map.of("room", serialize(room, user));
    }

    @Transactional
    public Map<String, Object> setSecret(Long id, Map<String, Object> body, AuthUser user) {
        String secret = Args.strOr(body, "", "secret").trim();
        if (!ComputerBrain.isValidNumber(secret)) {
            throw ApiException.badRequest("秘密数字必须是 4 位数字（0000-9999）");
        }
        GameRoom room = roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("对局不存在"));
        Integer side = room.sideOf(user.getId());
        if (side == null) {
            throw ApiException.forbidden("无权访问该对局");
        }
        if (!"setup".equals(room.getStatus()) && !"waiting".equals(room.getStatus())) {
            throw ApiException.conflict("当前状态不能设置数字");
        }
        if (side == 1) {
            room.setP1Secret(secret);
        } else {
            room.setP2Secret(secret);
        }
        if (!room.getP1Secret().isEmpty() && !room.getP2Secret().isEmpty()) {
            room.setStatus("playing");
            room.setStartedAt(Instant.now());
            room.setTurn(1);
        }
        room.setUpdatedAt(Instant.now());
        roomRepository.save(room);
        return Map.of("room", serialize(room, user));
    }

    @Transactional
    public Map<String, Object> makeGuess(Long id, Map<String, Object> body, AuthUser user) {
        String guess = Args.strOr(body, "", "guess").trim();
        if (!ComputerBrain.isValidNumber(guess)) {
            throw ApiException.badRequest("请输入 4 位数字（0000-9999）");
        }
        GameRoom room = roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("对局不存在"));
        Integer mySide = room.sideOf(user.getId());
        if (mySide == null) {
            throw ApiException.forbidden("无权访问该对局");
        }
        if (!"playing".equals(room.getStatus())) {
            throw ApiException.conflict("对局不在进行中");
        }
        if (!Objects.equals(room.getTurn(), mySide)) {
            throw ApiException.conflict("还没轮到你猜");
        }
        if (guessRepository.countByRoomIdAndSide(room.getId(), mySide) >= MAX_GUESSES_PER_SIDE) {
            throw ApiException.tooManyRequests("猜测次数过多，本局已结束");
        }
        String opponentSecret = room.opponentSecret(mySide);
        if (opponentSecret == null || opponentSecret.isEmpty()) {
            throw ApiException.conflict("对局数据异常：对手还没有设置数字");
        }

        int hits = ComputerBrain.countHits(opponentSecret, guess);
        GameGuess record = saveGuess(room, mySide, user.getId(), guess, hits);
        List<Map<String, Object>> results = new ArrayList<>();
        results.add(guessResult(record));

        if (hits == 4) {
            finish(room, mySide);
        } else if (room.isPve()) {
            List<ComputerBrain.GuessRecord> history = guessRepository
                    .findByRoomIdOrderByIdAsc(room.getId()).stream()
                    .filter(g -> g.getSide() == 2)
                    .map(g -> new ComputerBrain.GuessRecord(g.getGuess(), g.getHits()))
                    .toList();
            String computerGuess = new ComputerBrain(room.getDifficulty()).guessFor(history);
            int computerHits = ComputerBrain.countHits(room.getP1Secret(), computerGuess);
            GameGuess computerRecord = saveGuess(room, 2, null, computerGuess, computerHits);
            results.add(guessResult(computerRecord));
            if (computerHits == 4) {
                finish(room, 2);
            }
        } else {
            room.setTurn(3 - mySide);
            room.setUpdatedAt(Instant.now());
            roomRepository.save(room);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("room", serialize(room, user));
        data.put("results", results);
        return withMessage(data, "finished".equals(room.getStatus()) ? "猜中啦！" : "继续猜");
    }

    @Transactional
    public Map<String, Object> cancelRoom(Long id, AuthUser user) {
        GameRoom room = roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("对局不存在"));
        Integer mySide = room.sideOf(user.getId());
        if (mySide == null) {
            throw ApiException.forbidden("无权访问该对局");
        }
        if ("finished".equals(room.getStatus()) || "cancelled".equals(room.getStatus())) {
            throw ApiException.conflict("对局已经结束了");
        }
        Instant now = Instant.now();
        boolean wasWaiting = "waiting".equals(room.getStatus());
        String message;
        if (wasWaiting || ("setup".equals(room.getStatus()) && room.getStartedAt() == null)) {
            room.setStatus("cancelled");
            room.setFinishedAt(now);
            message = wasWaiting ? "已取消匹配" : "已退出对局";
        } else {
            room.setStatus("finished");
            room.setWinnerSide(3 - mySide);
            room.setFinishedAt(now);
            message = "你已认输，本局结束";
        }
        room.setUpdatedAt(now);
        roomRepository.save(room);
        return withMessage(Map.of("room", serialize(room, user)), message);
    }

    // ---------------------------------------------------------------- helpers

    private GameRoom activeRoom(AuthUser user) {
        return roomRepository.findActiveRooms(user.getId(), ACTIVE_STATUSES)
                .stream().findFirst().orElse(null);
    }

    private GameGuess saveGuess(GameRoom room, int side, Integer playerId, String guess, int hits) {
        GameGuess g = new GameGuess();
        g.setRoomId(room.getId());
        g.setSide(side);
        g.setPlayerId(playerId);
        g.setGuess(guess);
        g.setHits(hits);
        g.setCreatedAt(Instant.now());
        return guessRepository.save(g);
    }

    private static Map<String, Object> guessResult(GameGuess g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("side", g.getSide());
        m.put("guess", g.getGuess());
        m.put("hits", g.getHits());
        return m;
    }

    private void finish(GameRoom room, int winnerSide) {
        room.setStatus("finished");
        room.setWinnerSide(winnerSide);
        room.setFinishedAt(Instant.now());
        room.setUpdatedAt(Instant.now());
        roomRepository.save(room);
    }

    private Map<String, Object> serialize(GameRoom room, AuthUser user) {
        UserEntity viewer = userRepository.findById(user.getId()).orElse(null);
        return views.room(room, viewer, room.sideOf(user.getId()));
    }

    private String username(Integer id) {
        if (id == null) {
            return "";
        }
        return userRepository.findById(id).map(views::username).orElse("");
    }

    /**
     * Controllers need the message that Django's success_response() puts alongside data.
     * We stash it under a reserved key that the controller strips before wrapping.
     */
    private Map<String, Object> withMessage(Map<String, Object> data, String message) {
        Map<String, Object> wrapper = new LinkedHashMap<>(data);
        wrapper.put("__message__", message);
        return wrapper;
    }
}
