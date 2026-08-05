/*
 * Copyright (c) 2012 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

import java.util.Arrays;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import vavi.net.airplay.RtspServer;
import vavi.sound.sampled.airplay.AirPlayMixer;
import vavi.sound.sampled.airplay.AirPlayTargetDataLine;
import vavi.util.Debug;

import static vavi.sound.SoundUtil.volume;


/**
 * line. (airplay -> speaker)
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 * @version 0.00 2012/06/11 umjammer initial version <br>
 */
class TestCase {

    @Test
    void test() throws Exception {
        Debug.println(String.join(", ", Arrays.stream(RtspServer.RtspListener.RequestType.values()).map(Enum::toString).toArray(String[]::new)));
    }

    @Test
    void test2() throws Exception {
        Mixer.Info[] infos = AudioSystem.getMixerInfo();
        Arrays.stream(infos).forEach(i -> System.err.println(i + ", " + i.getClass().getName()));
    }

    @Test
    @DisplayName("via spi")
    @EnabledIfSystemProperty(named = "vavi.test", matches = "ide")
    void test3() throws Exception {
        // airplay
        Mixer mixer = AudioSystem.getMixer(AirPlayMixer.mixerInfo);
Debug.println(mixer.getMixerInfo());
        TargetDataLine airplay = (TargetDataLine) mixer.getLine(mixer.getLineInfo());
Debug.println(airplay.getLineInfo());
        airplay.open();
        airplay.start();
        AudioInputStream stream = new AudioInputStream(airplay);

        // speaker
        AudioFormat speakerFormat = airplay.getFormat();
        DataLine.Info speakerInfo = new DataLine.Info(SourceDataLine.class, speakerFormat);
Debug.println(speakerInfo);
        SourceDataLine speaker = (SourceDataLine) AudioSystem.getLine(speakerInfo);
        speaker.addLineListener(e -> Debug.println("@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@ line " + e.getType() + "."));
        speaker.open(speakerFormat);
        volume(speaker, .2d);
        speaker.start();

        byte[] buf = new byte[airplay.getBufferSize()];
        while (true) {
            int r = stream.read(buf);
            if (r < 0) {
Debug.println("XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX stream end.");
                break;
            }
//Debug.println("outgoing buffer: " + r);
            speaker.write(buf, 0, r);
        }

        speaker.drain();
        speaker.stop();
        speaker.close();

        airplay.close();
    }

    @Test
    @DisplayName("api direct")
    @EnabledIfSystemProperty(named = "vavi.test", matches = "ide")
    void test4() throws Exception {
        // airplay
        AudioFormat airplayFormat = new AudioFormat(44100, 16, 2, true, true);
        TargetDataLine airplay = new AirPlayTargetDataLine();
        airplay.open(airplayFormat);
        airplay.start();
        AudioInputStream stream = new AudioInputStream(airplay);

        // speakers
        AudioFormat speakerFormat = airplay.getFormat();
        DataLine.Info speakerInfo = new DataLine.Info(SourceDataLine.class, speakerFormat);
Debug.println(speakerInfo);
        SourceDataLine speaker = (SourceDataLine) AudioSystem.getLine(speakerInfo);
        speaker.addLineListener(e -> Debug.println("@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@@ line " + e.getType() + "."));
        speaker.open(speakerFormat);
        speaker.start();

        byte[] buf = new byte[airplay.getBufferSize()];
        while (true) {
            int r = stream.read(buf);
            if (r < 0) {
Debug.println("XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX stream end.");
                break;
            }
//Debug.println("outgoing buffer: " + r);
            speaker.write(buf, 0, r);
        }

        speaker.drain();
        speaker.stop();
        speaker.close();

        airplay.close();
    }
}
