@echo off
cd ../
call gradlew target_teavm_wasm_simd:makeMainWasmClientBundle
pause