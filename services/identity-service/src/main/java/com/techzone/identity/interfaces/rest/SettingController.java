package com.techzone.identity.interfaces.rest;

import com.techzone.identity.application.SettingService;
import com.techzone.identity.interfaces.rest.dto.SettingResponse;
import com.techzone.identity.interfaces.rest.dto.SettingUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping({"/api/identity/v1/settings", "/api/settings"})
public class SettingController {

    private final SettingService settingService;

    public SettingController(SettingService settingService) {
        this.settingService = settingService;
    }

    @GetMapping
    public ResponseEntity<List<SettingResponse>> list() {
        return ResponseEntity.ok(settingService.listAll().stream()
                .map(SettingResponse::from).toList());
    }

    @GetMapping("/{key}")
    public ResponseEntity<SettingResponse> get(@PathVariable String key) {
        return ResponseEntity.ok(SettingResponse.from(settingService.getByKey(key)));
    }

    @PutMapping("/{key}")
    public SettingResponse upsert(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String key,
            @Valid @RequestBody SettingUpdateRequest req) {
        return SettingResponse.from(settingService.upsert(
                Long.parseLong(jwt.getSubject()), key, req.value(), req.description(), req.isPublic()));
    }
}
