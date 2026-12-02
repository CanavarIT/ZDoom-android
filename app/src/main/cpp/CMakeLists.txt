# ZDoom for Android — compact build.
#
# Dependencies (SDL2, OpenAL Soft) are downloaded by app/build.gradle into
# app/.deps and passed in through ZD_DEPS_DIR. Parser/scanner sources and
# zdoom.pk3 are pre-generated, so no host tools are needed.
cmake_minimum_required(VERSION 3.22.1)
project(zdoom C CXX)

set(ZD_DEPS_DIR "" CACHE PATH "Folder with SDL2-<ver> and openal-soft-<ver>")
set(ZD_SDL_VERSION 2.30.9)
set(ZD_AL_VERSION 1.23.1)
set(SDL_SRC ${ZD_DEPS_DIR}/SDL2-${ZD_SDL_VERSION})
set(AL_SRC  ${ZD_DEPS_DIR}/openal-soft-${ZD_AL_VERSION})
foreach(d ${SDL_SRC} ${AL_SRC})
    if(NOT EXISTS ${d}/CMakeLists.txt)
        message(FATAL_ERROR "Missing ${d}. Run: gradlew :app:fetchDeps (needs internet), "
                            "or unpack the sources there by hand.")
    endif()
endforeach()

set(ZD ${CMAKE_CURRENT_SOURCE_DIR}/zdoom)
set(GEN ${CMAKE_CURRENT_SOURCE_DIR}/generated)

# ---------------------------------------------------------------- SDL2
set(SDL_SHARED ON  CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST   OFF CACHE BOOL "" FORCE)
set(SDL_TESTS  OFF CACHE BOOL "" FORCE)
set(SDL_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory(${SDL_SRC} sdl2)

# ---------------------------------------------------------------- OpenAL Soft (static)
set(LIBTYPE STATIC CACHE STRING "" FORCE)
set(ALSOFT_UTILS OFF CACHE BOOL "" FORCE)
set(ALSOFT_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ALSOFT_TESTS OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL_CONFIG OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL_HRTF_DATA OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL_AMBDEC_PRESETS OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL_UTILS OFF CACHE BOOL "" FORCE)
set(ALSOFT_EMBED_HRTF_DATA OFF CACHE BOOL "" FORCE)
set(ALSOFT_NO_CONFIG_UTIL ON CACHE BOOL "" FORCE)
add_subdirectory(${AL_SRC} openal EXCLUDE_FROM_ALL)

# ---------------------------------------------------------------- small libraries
include(${CMAKE_CURRENT_SOURCE_DIR}/sources.cmake)

add_library(zd_jpeg STATIC ${ZD_JPEG_SOURCES})
target_include_directories(zd_jpeg PRIVATE ${ZD}/jpeg-6b)

add_library(zd_bz2 STATIC ${ZD_BZ2_SOURCES})
target_compile_definitions(zd_bz2 PRIVATE BZ_NO_STDIO)

add_library(zd_lzma STATIC ${ZD_LZMA_SOURCES})
target_compile_definitions(zd_lzma PRIVATE _7ZIP_ST _7ZIP_PPMD_SUPPPORT)
target_include_directories(zd_lzma PRIVATE ${ZD}/lzma/C)

add_library(zd_gdtoa STATIC ${ZD_GDTOA_SOURCES})
target_compile_definitions(zd_gdtoa PRIVATE INFNAN_CHECK MULTIPLE_THREADS)
target_include_directories(zd_gdtoa PRIVATE ${GEN} ${ZD}/gdtoa)

add_library(zd_dumb STATIC ${ZD_DUMB_SOURCES})
target_compile_definitions(zd_dumb PRIVATE NEED_ITOA=1)
target_include_directories(zd_dumb PRIVATE ${ZD}/dumb/include)

add_library(zd_gme STATIC ${ZD_GME_SOURCES})
target_include_directories(zd_gme PRIVATE ${ZD}/game-music-emu ${ZD}/game-music-emu/gme)
target_compile_options(zd_gme PRIVATE -std=gnu++14 -w)

foreach(t zd_jpeg zd_bz2 zd_lzma zd_gdtoa zd_dumb)
    target_compile_options(${t} PRIVATE -w -O2 -fsigned-char)
endforeach()

# ---------------------------------------------------------------- engine
set(ZD_SYSTEM_SOURCES
    ${ZD}/src/posix/i_cd.cpp
    ${ZD}/src/posix/i_movie.cpp
    ${ZD}/src/posix/i_steam.cpp
    ${ZD}/src/posix/unix/i_specialpaths.cpp
    ${ZD}/src/posix/sdl/hardware.cpp
    ${ZD}/src/posix/sdl/i_gui.cpp
    ${ZD}/src/posix/sdl/i_input.cpp
    ${ZD}/src/posix/sdl/i_joystick.cpp
    ${ZD}/src/posix/sdl/i_main.cpp
    ${ZD}/src/posix/sdl/i_system.cpp
    ${ZD}/src/posix/sdl/i_timer.cpp
    ${ZD}/src/posix/sdl/i_touch.cpp
    ${ZD}/src/posix/sdl/sdlvideo.cpp
    ${ZD}/src/posix/sdl/st_start.cpp)

# The engine is loaded by SDLActivity as libmain.so and entered through SDL_main.
# IMPORTANT: ZDoom registers classes/actions/fields/properties via linker sections
# (areg/creg/freg/greg/yreg). __autostart.cpp defines the section *heads* and
# zzautozend.cpp the *tails*; every other object file must be linked between them.
# So __autostart.cpp has to be FIRST and zzautozend.cpp LAST in the whole link.
set(ZD_AUTOSTART ${ZD}/src/__autostart.cpp)
set(ZD_AUTOZEND  ${ZD}/src/zzautozend.cpp)
add_library(main SHARED ${ZD_AUTOSTART} ${ZD_FASTMATH_SOURCES} ${ZD_CORE_SOURCES} ${ZD_SYSTEM_SOURCES} ${ZD_AUTOZEND})

# Head/Tail markers must be emitted as writable PROGBITS, exactly like the registration
# entries (which carry relocations under -fPIC); otherwise lld splits them into
# different output sections and the Head..Tail range becomes empty.
set_source_files_properties(${ZD_AUTOSTART} ${ZD_AUTOZEND} PROPERTIES COMPILE_FLAGS "-fno-zero-initialized-in-bss")
# Registration entries are referenced only through the linker section, never by code.
target_link_options(main PRIVATE -Wl,--no-gc-sections)

set_source_files_properties(${ZD_FASTMATH_SOURCES} PROPERTIES COMPILE_FLAGS "-ffast-math -ffp-contract=fast")
# Files written for C++14 / old gcc. SDL's C sources are not affected.
set_target_properties(main PROPERTIES CXX_STANDARD 14 CXX_STANDARD_REQUIRED ON CXX_EXTENSIONS ON)

target_include_directories(main PRIVATE
    ${GEN}
    ${ZD}/src ${ZD}/src/g_strife ${ZD}/src/g_shared ${ZD}/src/g_inventory
    ${ZD}/src/oplsynth ${ZD}/src/sound ${ZD}/src/textures ${ZD}/src/timidity
    ${ZD}/src/wildmidi ${ZD}/src/xlat ${ZD}/src/scripting ${ZD}/src/scripting/vm
    ${ZD}/src/posix ${ZD}/src/posix/sdl ${ZD}/src/rapidjson
    ${ZD}/gdtoa ${ZD}/dumb/include ${ZD}/jpeg-6b ${ZD}/bzip2 ${ZD}/lzma/C
    ${ZD}/game-music-emu
    ${AL_SRC}/include ${AL_SRC}/include/AL)

target_compile_definitions(main PRIVATE
    NOASM NO_GTK NO_FMOD DISABLE_SSE NEED_STRUPR=1
    stricmp=strcasecmp strnicmp=strncasecmp __forceinline=inline
    SHARE_DIR="/usr/share/games/doom/")

target_compile_options(main PRIVATE
    -O2 -fsigned-char -fno-strict-aliasing -fwrapv -ffp-contract=off -w -Wno-error
    $<$<COMPILE_LANGUAGE:CXX>:-fno-rtti>
    $<$<COMPILE_LANGUAGE:CXX>:-Wno-c++11-narrowing>)

target_link_libraries(main PRIVATE
    zd_jpeg zd_bz2 zd_lzma zd_gdtoa zd_dumb zd_gme
    OpenAL SDL2 z log android)
