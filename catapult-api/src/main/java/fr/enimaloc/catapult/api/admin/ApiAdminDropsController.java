package fr.enimaloc.catapult.api.admin;

import fr.enimaloc.catapult.api.ApiPaths;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import fr.enimaloc.catapult.common.dto.admin.AdminDropsRefreshDto;
import fr.enimaloc.catapult.service.drops.AdminDropsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The Twitch drops campaigns this instance holds, and their refresh on demand (see {@link AdminDropsService}). */
@RestController
@RequestMapping(ApiPaths.ADMIN + "/drops")
@RequiredArgsConstructor
public class ApiAdminDropsController {

    private final AdminDropsService drops;

    @GetMapping
    public AdminDropsDto list() {
        return drops.view();
    }

    /** 200 with the outcome (a ttvdrops failure too), 409 while another refresh runs. */
    @PostMapping("/refresh")
    public AdminDropsRefreshDto refresh() {
        return drops.refresh();
    }
}
