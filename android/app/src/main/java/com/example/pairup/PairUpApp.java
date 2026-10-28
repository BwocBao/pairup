package com.example.pairup;

import android.app.Application;

import com.example.pairup.network.ApiClient;

/** Application: dựng sẵn tầng mạng (token store + Retrofit) trước khi màn đầu tiên mở. */
public class PairUpApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.init(this);
    }
}
