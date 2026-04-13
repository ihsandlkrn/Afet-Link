# CMake minimum versiyonu
cmake_minimum_required(VERSION 3.10.2)

# Proje adı
project("afetlink_mesh_security")

# Kütüphaneyi tanımla ve kaynak dosyasını göster
add_library(
        native-lib
        SHARED
        native-lib.cpp)

# Android'in log kütüphanesini bul
find_library(
        log-lib
        log)

# Kütüphaneleri birbirine bağla
target_link_libraries(
        native-lib
        ${log-lib})