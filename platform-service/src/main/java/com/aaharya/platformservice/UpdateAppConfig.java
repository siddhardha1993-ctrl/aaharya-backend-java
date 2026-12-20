package com.aaharya.platformservice;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

record UpdateAppConfig(
    @Min(1) Integer androidMinVersionCode,
    @Min(1) Integer androidLatestVersionCode,
    @Size(max=32) String androidLatestVersionName,
    Boolean forceUpdate,
    @Size(max=120) String updateTitle,
    @Size(max=500) String updateMessage,
    @Size(max=500) String playStoreUrl
) {}
