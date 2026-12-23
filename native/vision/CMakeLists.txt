cmake_minimum_required(VERSION 3.22)
project(buddyvision C CXX)
set(CMAKE_CXX_STANDARD 17)
# DEPS: where build.sh installed Leptonica and Tesseract (static)
find_package(OpenCV REQUIRED COMPONENTS core imgproc)
add_library(buddyvision SHARED vision.cpp jni.cpp)
target_include_directories(buddyvision PRIVATE ${DEPS}/include ${OpenCV_INCLUDE_DIRS})
target_link_libraries(buddyvision ${DEPS}/lib/libtesseract.a ${DEPS}/lib/libleptonica.a
    ${DEPS}/lib/libndk_compat.a ${DEPS}/lib/libcpu_features.a ${OpenCV_LIBS} jnigraphics log)
target_compile_options(buddyvision PRIVATE -O2 -fvisibility=hidden)
target_link_options(buddyvision PRIVATE -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL)

if(SELFTEST)
  add_executable(selftest vision.cpp selftest.cpp)
  target_include_directories(selftest PRIVATE ${DEPS}/include ${OpenCV_INCLUDE_DIRS})
  target_link_libraries(selftest ${DEPS}/lib/libtesseract.a ${DEPS}/lib/libleptonica.a
      ${DEPS}/lib/libndk_compat.a ${DEPS}/lib/libcpu_features.a ${OpenCV_LIBS})
  target_link_options(selftest PRIVATE -static)
  # OpenCV asks for -llog: an empty one, selftest.cpp has the functions
  file(WRITE ${CMAKE_BINARY_DIR}/empty.c "")
  add_library(logstub STATIC ${CMAKE_BINARY_DIR}/empty.c)
  set_target_properties(logstub PROPERTIES OUTPUT_NAME log LINKER_LANGUAGE CXX
      ARCHIVE_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/stub)
  add_dependencies(selftest logstub)
  target_link_directories(selftest PRIVATE ${CMAKE_BINARY_DIR}/stub)
endif()
