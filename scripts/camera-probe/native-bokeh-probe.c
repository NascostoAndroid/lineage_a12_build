// SPDX-License-Identifier: Apache-2.0
// Isolated A125M LiveFocus ABI probe. Offline processing is experimental and not ROM code.
#include <dlfcn.h>
#include <stdio.h>
#include <string.h>
#include <stdint.h>
#include <stddef.h>
#include <stdlib.h>
// Layout used by the A125M 1.0 plugin and its original libnode-jni caller.
// This test is specific to this ABI; it is not a generic Samsung plugin interface.
struct livefocus_buffer {
    int camera_id, flip_mode, frame_count, reserved;
    unsigned char *input_y, *input_uv, *output_y, *output_uv;
    int input_format, output_format, width, height;
    int output_width, output_height;
    int reserved72, byte_count, stride, reserved84, reserved88, reserved92;
    int auxiliary, reserved100;
};
_Static_assert(sizeof(struct livefocus_buffer) == 104, "Unexpected buffer ABI");
_Static_assert(offsetof(struct livefocus_buffer, auxiliary) == 96, "Unexpected role offset");
struct calibration_data { unsigned char *bytes; int length; };
static unsigned char *read_file(const char *path, long expected) {
    FILE *file = fopen(path, "rb");
    if (!file) { perror(path); return NULL; }
    if (fseek(file, 0, SEEK_END)) { fclose(file); return NULL; }
    long size = ftell(file);
    if (size <= 0 || size > 20000000 || (expected && size != expected)) {
        printf("INVALID_INPUT_SIZE %s bytes=%ld expected=%ld\n", path, size, expected);
        fclose(file); return NULL;
    }
    rewind(file);
    unsigned char *data = malloc((size_t) size);
    if (!data || fread(data, 1, (size_t) size, file) != (size_t) size) {
        free(data); fclose(file); return NULL;
    }
    fclose(file); return data;
}
static int process_pair(void *library, void *plugin, const char **paths, int width, int height) {
    if (width < 320 || height < 240 || width > 4000 || height > 3000 || width % 2 || height % 2) return 9;
    const int length = width * height * 3 / 2;
    printf("PROCESS_SIZE %dx%d\n", width, height);
    unsigned char *main_image = read_file(paths[0], length);
    unsigned char *aux_image = read_file(paths[1], length);
    unsigned char *calibration = read_file(paths[2], 760);
    unsigned char *output = malloc((size_t) length);
    int result = 6;
    if (!main_image || !aux_image || !calibration || !output) goto cleanup;
    memset(output, 0xa5, (size_t) length);
    int (*set)(void *, int, void *) = (int (*)(void *, int, void *))dlsym(library, "_ZN22LiveFocusCapturePlugin10set_pluginEiPv");
    int (*process)(void *) = (int (*)(void *))dlsym(library, "_ZN22LiveFocusCapturePlugin14process_pluginEv");
    if (!set || !process) goto cleanup;
    struct calibration_data cal = { calibration, 760 };
    // Samsung CONTROL_DS_MODE_DUAL_BOKEH_SINGLE, distinct from UI LIVE_FOCUS=28.
    int shot_mode = 46, blur_level = 5;
    int focus[] = { width / 2 - 20, height / 2 - 20, width / 2 + 20, height / 2 + 20 };
    struct livefocus_buffer main_buffer = {
        .camera_id = 23, .frame_count = 1, .input_y = main_image,
        .input_uv = main_image + width * height, .input_format = 3, .output_format = 3,
        .width = width, .height = height, .byte_count = length, .stride = width,
    };
    struct livefocus_buffer aux_buffer = main_buffer;
    aux_buffer.input_y = aux_image; aux_buffer.input_uv = aux_image + width * height;
    aux_buffer.auxiliary = 1;
    struct livefocus_buffer out_buffer = main_buffer;
    out_buffer.input_y = NULL; out_buffer.input_uv = NULL;
    out_buffer.width = 0; out_buffer.height = 0;
    out_buffer.output_width = width; out_buffer.output_height = height;
    out_buffer.output_y = output; out_buffer.output_uv = output + width * height;
    struct { int command; void *value; } settings[] = {
        {8, &cal}, {12, &shot_mode}, {9, &blur_level}, {1, focus},
        {0, &main_buffer}, {0, &aux_buffer}, {0, &out_buffer}
    };
    for (size_t i = 0; i < sizeof(settings) / sizeof(settings[0]); i++) {
        int status = set(plugin, settings[i].command, settings[i].value);
        printf("SET command=%d status=%d\n", settings[i].command, status);
        if (status) goto cleanup;
    }
    int status = process(plugin);
    int different = memcmp(output, main_image, (size_t) length) != 0;
    printf("PROCESSED status=%d differsFromMain=%d\n", status, different);
    FILE *file = fopen(paths[3], "wb");
    if (!file || fwrite(output, 1, (size_t) length, file) != (size_t) length) {
        if (file) fclose(file);
        goto cleanup;
    }
    fclose(file);
    // A changed buffer is only an ABI smoke result, not proof of a correct depth map or effect.
    result = status ? 7 : different ? 0 : 8;
cleanup:
    free(main_image); free(aux_image); free(calibration); free(output);
    return result;
}
int main(int argc, char **argv) {
    const char *path = "/vendor/lib64/libDualCamBokehCapture.camera.samsung.so";
    int process_mode = (argc == 6 || argc == 8) && strcmp(argv[1], "--process") == 0;
    int width = argc == 8 ? atoi(argv[2]) : 640;
    int height = argc == 8 ? atoi(argv[3]) : 480;
    int initialize = process_mode || (argc == 2 && strcmp(argv[1], "--initialize") == 0);
    int processing_result = 0;
    setbuf(stdout, NULL);
    void *library = dlopen(path, RTLD_NOW | RTLD_LOCAL);
    if (!library) { printf("LOAD_FAIL %s\n", dlerror()); return 1; }
    const char *(*version_name)(void) = (const char *(*)(void))dlsym(library, "getVersionName");
    int (*version_code)(void) = (int (*)(void))dlsym(library, "getVersionCode");
    void *(*create)(void) = (void *(*)(void))dlsym(library, "LiveFocusCapture_initialize");
    void (*destroy)(void *) = (void (*)(void *))dlsym(library, "LiveFocusCapture_destroy");
    int (*start)(void *) = (int (*)(void *))dlsym(library, "_ZN22LiveFocusCapturePlugin11init_pluginEv");
    int (*stop)(void *) = (int (*)(void *))dlsym(library, "_ZN22LiveFocusCapturePlugin13deinit_pluginEv");
    if (!version_name || !version_code || !create || !destroy || !start || !stop) {
        puts("MISSING_SYMBOL"); dlclose(library); return 2;
    }
    printf("LOADED version=%s code=%d\n", version_name(), version_code());
    if (initialize) {
        if (version_code() != 100) { puts("UNSUPPORTED_PLUGIN_VERSION"); dlclose(library); return 3; }
        void *plugin = create();
        if (!plugin) { puts("CREATE_FAIL"); dlclose(library); return 4; }
        puts("CREATED");
        int status = start(plugin);
        printf("INITIALIZED status=%d\n", status);
        if (!status && process_mode) processing_result = process_pair(library, plugin, (const char **)(argv + (argc == 8 ? 4 : 2)), width, height);
        int cleanup = stop(plugin);
        printf("DEINITIALIZED status=%d\n", cleanup);
        destroy(plugin);
        puts("DESTROYED");
        if (status || cleanup) { dlclose(library); return 5; }
    }
    dlclose(library);
    if (processing_result) { printf("RESULT FAIL_PROCESS status=%d\n", processing_result); return processing_result; }
    puts(process_mode ? "RESULT PASS_PROCESS_ABI effectValidation=pending" : "RESULT PASS_PLUGIN_ABI imageProcessing=false");
    return 0;
}
