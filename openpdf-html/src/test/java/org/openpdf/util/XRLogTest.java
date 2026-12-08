package org.openpdf.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class XRLogTest {

    private final List<LogRecord> records = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord logRecord) {
            records.add(logRecord);
        }

        @Override
        public void flush() {
            // the records are kept in memory
        }

        @Override
        public void close() {
            // the records are kept in memory
        }
    };
    private final Logger logger = Logger.getLogger(XRLog.LOAD);
    private boolean loggingEnabled;
    private Level level;

    @BeforeEach
    void captureLogRecords() {
        loggingEnabled = XRLog.isLoggingEnabled();
        level = logger.getLevel();
        logger.addHandler(handler);
        logger.setLevel(Level.ALL);
    }

    @AfterEach
    void restoreLogging() {
        logger.removeHandler(handler);
        logger.setLevel(level);
        XRLog.setLoggingEnabled(loggingEnabled);
    }

    @Test
    void messagesGoToTheSystemLoggerOfTheJdk() {
        XRLog.setLoggingEnabled(true);
        IllegalStateException problem = new IllegalStateException("problem");

        XRLog.load(Level.WARNING, "cannot load image", problem);
        XRLog.load(Level.FINE, "loading image");

        assertThat(records).hasSize(2);
        assertThat(records.getFirst().getLevel()).isEqualTo(Level.WARNING);
        assertThat(records.getFirst().getMessage()).isEqualTo("cannot load image");
        assertThat(records.getFirst().getThrown()).isSameAs(problem);
        assertThat(records.getLast().getLevel()).isEqualTo(Level.FINE);
    }

    @Test
    void nothingIsLoggedWhenLoggingIsDisabled() {
        XRLog.setLoggingEnabled(false);

        XRLog.load(Level.SEVERE, "not logged");

        assertThat(records).isEmpty();
    }

    @Test
    void levelsAreMappedToTheLevelsOfTheSystemLogger() {
        assertThat(XRLog.toSystemLevel(Level.SEVERE)).isEqualTo(System.Logger.Level.ERROR);
        assertThat(XRLog.toSystemLevel(Level.WARNING)).isEqualTo(System.Logger.Level.WARNING);
        assertThat(XRLog.toSystemLevel(Level.INFO)).isEqualTo(System.Logger.Level.INFO);
        assertThat(XRLog.toSystemLevel(Level.CONFIG)).isEqualTo(System.Logger.Level.DEBUG);
        assertThat(XRLog.toSystemLevel(Level.FINE)).isEqualTo(System.Logger.Level.DEBUG);
        assertThat(XRLog.toSystemLevel(Level.FINER)).isEqualTo(System.Logger.Level.TRACE);
        assertThat(XRLog.toSystemLevel(Level.FINEST)).isEqualTo(System.Logger.Level.TRACE);
        assertThat(XRLog.toSystemLevel(Level.ALL)).isEqualTo(System.Logger.Level.ALL);
        assertThat(XRLog.toSystemLevel(Level.OFF)).isEqualTo(System.Logger.Level.OFF);
    }

    @Test
    void setLevelSetsTheLevelOfTheJavaUtilLogger() {
        XRLog.setLevel(XRLog.LOAD, Level.WARNING);

        assertThat(logger.getLevel()).isEqualTo(Level.WARNING);
    }
}
