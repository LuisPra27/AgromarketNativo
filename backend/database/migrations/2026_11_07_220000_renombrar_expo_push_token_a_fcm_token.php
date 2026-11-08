<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * La columna se llamaba expo_push_token y desde la migración a FCM guardaba
 * tokens de Firebase, no de Expo: el nombre mentía sobre el contenido.
 *
 * No se tocan los datos, solo el nombre. Los tokens que ya están guardados son
 * tokens válidos de FCM (142 caracteres, con el formato <id>:APA91b...), así
 * que siguen sirviendo tal cual.
 */
return new class extends Migration
{
    public function up(): void
    {
        Schema::table('usuarios', function (Blueprint $table) {
            $table->renameColumn('expo_push_token', 'fcm_token');
        });
    }

    public function down(): void
    {
        Schema::table('usuarios', function (Blueprint $table) {
            $table->renameColumn('fcm_token', 'expo_push_token');
        });
    }
};
