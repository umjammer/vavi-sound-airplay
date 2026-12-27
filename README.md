[![release](https://jitpack.io/v/umjammer/vavi-sound-airplay.svg)](https://jitpack.io/#umjammer/vavi-sound-airplay)
[![Java CI](https://github.com/umjammer/vavi-sound-airplay/actions/workflows/maven.yml/badge.svg)](https://github.com/umjammer/vavi-sound-airplay/actions/workflows/maven.yml)
[![CodeQL](https://github.com/umjammer/vavi-sound-airplay/actions/workflows/codeql-analysis.yml/badge.svg)](https://github.com/umjammer/vavi-sound-airplay/actions/workflows/codeql-analysis.yml)
![Java](https://img.shields.io/badge/Java-25-b07219)

# vavi-sound-airplay

<img alt="logo" src="src/test/resources/duke_airplay.png" width="160" />

 * It emulates an Airport Express for the purpose of streaming music from iTunes and compatible iPods.
 * It implements a server for the Apple RAOP protocol.
 * **Now it works as `javax.sound.sampled.spi`!**

this project is a fork of [RPlay](https://github.com/bencall/RPlay) by Benjamin de Callatay

## Install

 * maven: https://jitpack.io/#umjammer/vavi-sound-airplay
 * create key.pk8 from [sharport](https://github.com/albertz/shairport/blob/3892180dde4aefec7a97581d9beda8bee7f68fa8/shairport.c#L1156-L1178) and copy into your class path

```shell
 $ openssl pkcs8 -topk8 -inform PEM -outform DER -nocrypt -in key.pem -out key.pk8
 $ cp key.pk8 src/test/resources
```

## Usage

### Got "Connection ended." soon

```shell
$ sudo killall -HUP mDNSResponder
```

### Auto start

A receiver does nothing until a sender is pointed at it. Auto start does that for you: as soon as
the service is announced, it waits for a sender on this host to notice the receiver, selects it as
that sender's output and starts playback. On shutdown the sender's output is put back.

It is **off unless switched on**, because it reaches out and changes the state of another
application:

```shell
 $ java -Dvavi.net.airplay.autostart=true ...
```

| system property | default | meaning |
|---|---|---|
| `vavi.net.airplay.autostart` | `false` | the kill switch, nothing is driven unless this is `true` |
| `vavi.net.airplay.autostart.client` | first available | which sender to drive, by `AirPlayStarter#getName()` |
| `vavi.net.airplay.autostart.play` | `true` | `false` routes the output without starting playback |
| `vavi.net.airplay.autostart.timeout` | `30` | seconds to wait for the sender to discover the receiver |

Failing to auto start is never fatal, the receiver stays announced and can still be selected by
hand.

Senders are plugged in through `vavi.net.airplay.AirPlayStarter`, found with `ServiceLoader`.
`MusicAppStarter` (`music`) ships with the project and drives macOS Music.app over AppleScript. To
drive another client, implement the interface and add a line to
`META-INF/services/vavi.net.airplay.AirPlayStarter`.

### Testing with Music.app

`MusicAppTest` announces a receiver, lets auto start hand it to Music.app, and asserts that audio
keeps arriving for 25 seconds, because a receiver that gets the RTSP framing or the timing channel
wrong streams for about 10 seconds and is then dropped by Music.app.

It needs a real Music.app with at least one track that is on this disk, so it only runs on request:

```shell
 $ MUSIC_APP_TEST=true mvn test -Dtest=MusicAppTest
```

Only one receiver can be up at a time: the Bonjour instance name is `<mac>@<name>`, and Music.app
keeps a single device per hardware address, so a second receiver on the same host displaces the
first instead of appearing beside it.

Notes about recent Music.app:

 * it does not list a receiver whose Bonjour service cannot be resolved, so the service has to be
   published on a reachable interface, not on loopback
 * macOS runs its own AirPlay receiver on port 5000, so the RTSP port is bound before the
   announcement and the announcement carries the port that was actually obtained
 * artwork is pushed as `SET_PARAMETER` bodies of several hundred kilobytes, which have to be framed
   by `Content-Length`
 * the `SETUP` response has to name our own `control_port` and `timing_port`, and the receiver has to
   drive the NTP timing exchange, or Music.app pauses after a few seconds

## References

### These libraries are included in RPlay:

 * ~~http://www.bouncycastle.org/latest_releases.html~~
 * ~~http://commons.apache.org/~~
 * https://github.com/albertz/shairport
 * ~~https://github.com/soiaf/Java-Apple-Lossless-decoder~~ https://github.com/umjammer/vavi-sound-alac
 * ~~http://jmdns.sourceforge.net~~ https://github.com/jmdns/jmdns
 * https://github.com/music-assistant/airplay-cli

### Thanks

* Big thanks to David Hammerton for releasing an ALAC decoder and to soiaf for porting it to Java (https://github.com/soiaf/Java-Apple-Lossless-decoder).
* Thanks to Jame Laird for his C implementation (shairport - https://github.com/albertz/shairport)
* Thanks to anyone involved in one of the libraries i used for creating this software.

### Contributors

 * [David Hammerton]
 * [James Laird]
 * [soiaf]
 * [adeward](https://github.com/adeward)
 * [jblezoray](https://github.com/jblezoray)
 * [Maik Schulz] for Mac OS X bundle (now obsolete)
 * [csholmq]
 * Everyone who has helped with shairport, the alac decoder (or the java port of it), apache commons lib or bouncycastle lib (see their README)

## TODO

 * ~~be javax.sound.sampled.spi~~
 * ~~javax.sound.sampled.Port ???~~ current usage is correct. "port" is for controllers like volume, mute switch etc.
 * [JustePort](http://nanocrew.net/software/justeport/) (WIP)
 * [jjjuste](http://www.acooke.org/jara/jjjuste/) (not tested)
 * [JAirPort](https://github.com/froks/JAirPort) (not work)

---

<sub>image designed by @umjammer, drawn by nano banana</sub>
