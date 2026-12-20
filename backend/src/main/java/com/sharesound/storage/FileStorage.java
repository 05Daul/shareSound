package com.sharesound.storage;

import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.Resource;

/** 업로드 파일 저장소. 서비스 코드는 로컬이나 S3 구현을 알지 못한다. */
public interface FileStorage {
    /** 파일을 저장하고 DB에 넣을 키를 돌려준다. */
    String save(String folder, String extension, InputStream content) throws IOException;

    /** 정해진 키로 저장한다. 같은 키가 있으면 통째로 바꾼다(재실행해도 결과가 같다). */
    void put(String key, InputStream content) throws IOException;

    InputStream open(String key) throws IOException;

    /** 스트리밍용. 없는 키면 {@code exists()}가 false인 리소스를 돌려준다. */
    Resource load(String key);

    void delete(String key) throws IOException;
}
