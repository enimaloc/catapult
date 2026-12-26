package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.service.ApiService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin drops tab's refresh, forwarded to catapult-api: 200 with its outcome (a ttvdrops failure too), 409 while
 * another refresh runs, 502 when catapult-api is unreachable.
 */
@RestController
@RequestMapping("/admin/drops")
@RequiredArgsConstructor
public class AdminDropsController {
    private final ApiService apiService;
    private final ModelFiller filler;

    @PostMapping("/refresh")
    public ResponseEntity<AdminDropsRefreshDto> refresh() {
        AdminAccess.require(filler);
        ApiService.AdminCall<AdminDropsRefreshDto> call = apiService.adminRefreshDrops();
        return ResponseEntity.status(call.status()).body(call.ok() ? call.body() : null);
    }
}
