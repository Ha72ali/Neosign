
package com.neotecx.neosign.appinfo;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppInfoService {

    private final AppInfoRepository repository;

    public AppInfoService(AppInfoRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public AppInfoResponse getApplicationInfo() {
        AppInfo info = repository.findById(1L)
            .orElseThrow(() ->
                new IllegalStateException(
                    "Application info not initialized"
                )
            );

        return new AppInfoResponse(
            info.getAppName(),
            info.getAppVersion(),
            info.getStatus()
        );
    }
}
