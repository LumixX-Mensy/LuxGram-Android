// This file is part of LuxGram. Licensed under GNU GPL v. 2 or later.
//
#include "lux_patch.h"

#include <cstdio>
#include <fcntl.h>
#include <jni.h>
#include <string>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

namespace {

// A file as if it was in the memory.
struct Mapped {
	LuxPatch::Span span;
	explicit Mapped(const char *path) {
		const int file = open(path, O_RDONLY | O_CLOEXEC);
		struct stat info = {};
		if (file >= 0 && !fstat(file, &info) && info.st_size > 0) {
			void *data = mmap(nullptr, size_t(info.st_size), PROT_READ, MAP_PRIVATE, file, 0);
			if (data != MAP_FAILED) {
				span = { static_cast<const uint8_t*>(data), uint64_t(info.st_size) };
			}
		}
		if (file >= 0) {
			close(file);
		}
	}
	~Mapped() {
		if (span.data) {
			munmap(const_cast<uint8_t*>(span.data), size_t(span.size));
		}
	}
};

std::string text(JNIEnv *env, jstring value) {
	const char *chars = env->GetStringUTFChars(value, nullptr);
	std::string result = chars ? chars : "";
	if (chars) {
		env->ReleaseStringUTFChars(value, chars);
	}
	return result;
}

} // namespace

extern "C" JNIEXPORT jboolean JNICALL Java_com_radolyn_ayugram_LuxPatch_nApply(JNIEnv *env, jclass, jstring old, jstring patch, jstring to) {
	const Mapped installed(text(env, old).c_str()), changes(text(env, patch).c_str());
	if (!installed.span.data || !changes.span.data) {
		return JNI_FALSE;
	}
	FILE *file = fopen(text(env, to).c_str(), "wb");
	if (!file) {
		return JNI_FALSE;
	}
	const bool good = LuxPatch::Apply({ installed.span }, changes.span, [&](int index, const uint8_t *data, size_t size) {
		return !index && fwrite(data, 1, size, file) == size;
	}, nullptr);
	const bool closed = !fclose(file);
	return (good && closed) ? JNI_TRUE : JNI_FALSE;
}
