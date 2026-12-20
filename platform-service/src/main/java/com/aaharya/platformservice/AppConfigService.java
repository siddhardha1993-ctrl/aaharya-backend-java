package com.aaharya.platformservice;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.aaharya.security.ApiError;

@Service
class AppConfigService {
    private static final String KEY = "android_version";
    private final JdbcTemplate db;

    AppConfigService(JdbcTemplate db) { this.db = db; }

    @Transactional
    Map<String,Object> getAndroidVersion() {
        ensureDefault();
        return response();
    }

    @Transactional
    Map<String,Object> updateAndroidVersion(UpdateAppConfig request) {
        ensureDefault();
        if (request.playStoreUrl() != null && !validHttpUrl(request.playStoreUrl()))
            throw ApiError.bad("playStoreUrl must be an absolute HTTP or HTTPS URL");
        db.update("""
            update app_configs set
              android_min_version_code=coalesce(?,android_min_version_code),
              android_latest_version_code=coalesce(?,android_latest_version_code),
              android_latest_version_name=coalesce(?,android_latest_version_name),
              force_update=coalesce(?,force_update),
              update_title=coalesce(?,update_title),
              update_message=coalesce(?,update_message),
              play_store_url=coalesce(?,play_store_url),
              updated_at=now()
            where key=?
            """, request.androidMinVersionCode(), request.androidLatestVersionCode(),
                request.androidLatestVersionName(), request.forceUpdate(), request.updateTitle(),
                request.updateMessage(), request.playStoreUrl(), KEY);
        return response();
    }

    private void ensureDefault() {
        db.update("""
            insert into app_configs(id,key,android_min_version_code,android_latest_version_code,
              android_latest_version_name,force_update,update_title,update_message,play_store_url,created_at,updated_at)
            values (?,?,1,1,'1.0.7',true,'Update Required',
              'A new version of Vastramira is available on Google Play. Please update to continue.',
              'https://play.google.com/store/apps/details?id=com.vastramira.store',now(),now())
            on conflict(key) do nothing
            """, Ids.create(), KEY);
    }

    private Map<String,Object> response() {
        Map<String,Object> row = db.queryForMap("""
            select android_min_version_code,android_latest_version_code,android_latest_version_name,
              force_update,update_title,update_message,play_store_url
            from app_configs where key=?
            """, KEY);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("androidMinVersionCode", ((Number)row.get("android_min_version_code")).intValue());
        result.put("androidLatestVersionCode", ((Number)row.get("android_latest_version_code")).intValue());
        result.put("androidLatestVersionName", row.get("android_latest_version_name"));
        result.put("forceUpdate", row.get("force_update"));
        result.put("updateTitle", row.get("update_title"));
        result.put("updateMessage", row.get("update_message"));
        result.put("playStoreUrl", row.get("play_store_url"));
        return result;
    }

    private static boolean validHttpUrl(String value) {
        try {
            URI uri = URI.create(value);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                && uri.getHost() != null;
        } catch (IllegalArgumentException ex) { return false; }
    }
}
