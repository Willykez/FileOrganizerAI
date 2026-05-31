package com.willykez.fileorganizer;

import android.app.Application;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

public class FileOrganizerApp extends Application {

    /** Single shared Gson instance (thread-safe for reads). */
    public static Gson gson;

    @Override
    public void onCreate() {
        super.onCreate();
        gson = new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .create();
    }
}
