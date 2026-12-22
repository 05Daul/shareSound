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
    void 트랙과_연결_없는_클립을_저장하고_읽는다() {
        User user = users.save(new User("minseo"));
        Track older = tracks.saveAndFlush(new Track(user, "첫 곡", "tracks/a.mp3", null, 200));
        Track newer = tracks.saveAndFlush(new Track(user, "두번째 곡", "tracks/b.mp3", null, 180));
        Clip clip = clips.saveAndFlush(new Clip(user, null, "첫 영상", "clips/a.mp4", 42));

        assertThat(clip.getTrack()).isNull();
        assertThat(tracks.findById(older.getId())).isPresent();
        assertThat(tracks.findById(newer.getId())).isPresent();
        assertThat(clips.findById(clip.getId())).isPresent();
    }

    @Test
    void 클립은_60초를_넘길_수_없다() {
        User user = new User("minseo");
        assertThatThrownBy(() -> new Clip(user, null, null, "v.mp4", 61))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
