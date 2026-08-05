/*
 * Copyright (c) 2020 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package vavi.sound.sampled.airplay;

import java.io.InputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Properties;

import javax.sound.sampled.Mixer;
import javax.sound.sampled.Mixer.Info;
import javax.sound.sampled.spi.MixerProvider;


/**
 * AirPlayMixerProvider.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (umjammer)
 * @version 0.00 2020/10/18 umjammer initial version <br>
 */
public class AirPlayMixerProvider extends MixerProvider {

    static {
        try {
            try (InputStream is = AirPlayMixer.class.getResourceAsStream("/META-INF/maven/vavi/vavi-sound-airplay/pom.properties")) {
                if (is != null) {
                    Properties props = new Properties();
                    props.load(is);
                    version = props.getProperty("version", "undefined in pom.properties");
                } else {
                    version = System.getProperty("vavi.test.version", "undefined");
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static final String version;

    private static final Logger logger = System.getLogger(AirPlayMixerProvider.class.getName());

    @Override
    public Info[] getMixerInfo() {
        return new Info[] { AirPlayMixer.mixerInfo };
    }

    @Override
    public Mixer getMixer(Info info) {
        if (info == AirPlayMixer.mixerInfo) {
logger.log(Level.DEBUG, "★1 info: " + info);
            AirPlayMixer mixer = new AirPlayMixer();
            return mixer;
        } else {
logger.log(Level.DEBUG, "not suitable for this provider: " + info);
            throw new IllegalArgumentException("info is not suitable for this provider");
        }
    }
}
