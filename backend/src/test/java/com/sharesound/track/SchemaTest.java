package com.sharesound.track;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sharesound.clip.Clip;
import com.sharesound.clip.ClipRepository;
import com.sharesound.user.User;
import com.sharesound.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SchemaTest {
    @Autowired UserRepository users;
    @Autowired TrackRepository tracks;
    @Autowired ClipRepository clips;

    @Test
    void 트랙과_연결_없는_클립을_저장하고_최신순으로_읽는다() {
        User user = users.save(new User("minseo"));
        Track older = tracks.saveAndFlush(new Track(user, "첫 곡", "tracks/a.mp3", null, 200));
        Track newer = tracks.saveAndFlush(new Track(user, "두번째 곡", "tracks/b.mp3", null, 180));
        Clip clip = clips.saveAndFlush(new Clip(user, null, "첫 영상", "clips/a.mp4", 42));

        assertThat(clip.getTrack()).isNull();
        // 다른 테스트가 커밋해 둔 트랙이 같은 DB에 있을 수 있어 두 트랙의 상대 순서만 본다.
        assertThat(tracks.findAllByOrderByCreatedAtDesc()).extracting(Track::getId)
                .containsSubsequence(newer.getId(), older.getId());
    }

    @Test
    void 클립은_60초를_넘길_수_없다() {
        User user = new User("minseo");
        assertThatThrownBy(() -> new Clip(user, null, null, "v.mp4", 61))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
