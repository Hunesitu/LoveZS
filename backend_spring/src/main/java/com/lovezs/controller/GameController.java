package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.security.AuthUser;
import com.lovezs.service.GameService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/games")
@RequiredArgsConstructor
public class GameController {

    private final GameService gameService;

    @GetMapping("/stats/")
    public Map<String, Object> stats() {
        return ApiResponse.success(gameService.stats(AuthUser.require()));
    }

    @PostMapping("/pve/")
    public Map<String, Object> startPve(@RequestBody(required = false) Map<String, Object> body) {
        return ApiResponse.success(gameService.startPve(body == null ? Map.of() : body,
                AuthUser.require()), "人机对战已开始");
    }

    @PostMapping("/match/")
    public Map<String, Object> match() {
        return ApiResponse.successWrapped(gameService.matchPvp(AuthUser.require()));
    }

    @GetMapping("/room/")
    public Map<String, Object> currentRoom() {
        return ApiResponse.success(gameService.currentRoom(AuthUser.require()));
    }

    @GetMapping("/room/{id}/")
    public Map<String, Object> roomDetail(@PathVariable Long id) {
        return ApiResponse.success(gameService.roomDetail(id, AuthUser.require()));
    }

    @PostMapping("/room/{id}/secret/")
    public Map<String, Object> setSecret(@PathVariable Long id,
                                         @RequestBody Map<String, Object> body) {
        return ApiResponse.success(gameService.setSecret(id, body, AuthUser.require()),
                "数字已设置");
    }

    @PostMapping("/room/{id}/guess/")
    public Map<String, Object> makeGuess(@PathVariable Long id,
                                         @RequestBody Map<String, Object> body) {
        return ApiResponse.successWrapped(gameService.makeGuess(id, body, AuthUser.require()));
    }

    @PostMapping("/room/{id}/cancel/")
    public Map<String, Object> cancel(@PathVariable Long id) {
        return ApiResponse.successWrapped(gameService.cancelRoom(id, AuthUser.require()));
    }
}
