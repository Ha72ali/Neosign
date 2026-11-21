
package com.neotecx.neosign.appinfo;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/app-info")
public class AppInfoController {

    private final AppInfoService service;

    public AppInfoController(AppInfoService service) {
        this.service = service;
    }

    @GetMapping
    public AppInfoResponse getAppInfo() {
        return service.getApplicationInfo();
    }
}
