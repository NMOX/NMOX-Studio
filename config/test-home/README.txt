The home folder of the tests. Maven copies this folder to target/test-home
of each module, and the test JVM's user.home is there: a test that writes
"into the home folder" cannot reach the one of the person who runs it.
