// LuxGram: org.telegram.utils.recorder.audio.VoiceChanger
#include <jni.h>
#include <exception>
#include "lux_voice.h"

namespace {

lux::VoiceChanger *Get(jlong handle) {
	return reinterpret_cast<lux::VoiceChanger*>(static_cast<intptr_t>(handle));
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nCreate(JNIEnv *env, jclass, jint voice, jint rate, jfloatArray character) {
	if (voice <= 0 || voice >= lux::kVoices) {
		return 0;
	}
	auto known = std::vector<float>();
	if (character) {
		known.resize(size_t(env->GetArrayLength(character)));
		env->GetFloatArrayRegion(character, 0, jsize(known.size()), known.data());
	}
	return static_cast<jlong>(reinterpret_cast<intptr_t>(new lux::VoiceChanger(lux::Voice(voice), rate, known)));
}

JNIEXPORT void JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nDestroy(JNIEnv *, jclass, jlong handle) {
	delete Get(handle);
}

JNIEXPORT void JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nPush(JNIEnv *env, jclass, jlong handle, jobject buffer, jint offset, jint count) {
	const auto data = static_cast<const uint8_t*>(env->GetDirectBufferAddress(buffer));
	Get(handle)->push(reinterpret_cast<const int16_t*>(data + offset), size_t(count));
}

JNIEXPORT void JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nFinish(JNIEnv *, jclass, jlong handle) {
	Get(handle)->finish();
}

JNIEXPORT jint JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nReady(JNIEnv *, jclass, jlong handle) {
	return jint(Get(handle)->ready());
}

JNIEXPORT jint JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nPull(JNIEnv *env, jclass, jlong handle, jobject buffer, jint offset, jint count) {
	const auto data = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
	return jint(Get(handle)->pull(reinterpret_cast<int16_t*>(data + offset), size_t(count)));
}

JNIEXPORT jfloatArray JNICALL Java_org_telegram_utils_recorder_audio_VoiceChanger_nCharacter(JNIEnv *env, jclass, jlong handle) {
	const auto character = Get(handle)->character();
	const auto result = env->NewFloatArray(jsize(character.size()));
	if (result) {
		env->SetFloatArrayRegion(result, 0, jsize(character.size()), character.data());
	}
	return result;
}

} // extern "C"
