package com.orbit.assistant.core.cap.root

import com.orbit.assistant.core.cap.root.RootCommandClass.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class RootCommandClassTest {
    private fun readOnly(vararg commands: String) = commands.forEach { assertEquals(it, Kind.ReadOnly, RootCommandClass.classify(it)) }
    private fun changes(vararg commands: String) = commands.forEach { assertEquals(it, Kind.Changes, RootCommandClass.classify(it)) }

    @Test
    fun readingCommandsRunDirectly() = readOnly(
        "ls -la /data/data/com.example.app",
        "cat /data/data/com.example.app/shared_prefs/settings.xml",
        "du -sh /sdcard/* 2>/dev/null",
        "stat /data/system/packages.xml",
        "find /sdcard/Download -name '*.apk' -size +10M",
        "ls /data/app | head -n 20; df -h",
        "id && getprop ro.build.version.release",
        "grep -r 'token' /data/data/com.example.app/shared_prefs 2>&1 | wc -l",
        "/system/bin/ls -l /data/local/tmp",
        "toybox ls /data",
        "LANG=C ls /data",
        "echo \\\$HOME",
        "echo '\$HOME'",
        "pm list packages -3",
        "cmd package list packages",
        "settings get secure enabled_accessibility_services",
        "settings --user 0 list global",
        "dumpsys battery",
        "logcat -d -t 100",
        "mount",
        "date",
        "sort /data/system/packages.list | uniq",
        "echo hi >&2",
        "cat < /data/system/packages.list",
        "{ ls /data; ls /sdcard; }",
        "(cd /data/data && ls)",
    )

    @Test
    fun sqliteQueriesThatOnlyReadRunDirectly() = readOnly(
        "sqlite3 /data/data/com.example.app/databases/notes.db 'SELECT title FROM notes LIMIT 10'",
        "sqlite3 -header -csv /data/data/com.example.app/databases/notes.db \"select count(*) from notes;\"",
        "sqlite3 /data/data/com.example.app/databases/notes.db .tables",
        "sqlite3 notes.db 'PRAGMA table_info(notes)'",
        "sqlite3 notes.db '.schema notes'",
    )

    @Test
    fun writesAndDeletesNeedTheUsersOk() = changes(
        "rm -rf /sdcard/Download/old",
        "mv /sdcard/a /sdcard/b",
        "cp /data/data/com.example.app/databases/a.db /sdcard/",
        "echo 1 > /sys/class/leds/x/brightness",
        "cat a >> /sdcard/log.txt",
        "ls /data | tee /sdcard/list.txt",
        "pm uninstall com.example.app",
        "pm clear com.example.app",
        "cmd package uninstall com.example.app",
        "settings put global adb_enabled 0",
        "dd if=/dev/zero of=/dev/block/sda bs=1M count=1",
        "mount -o remount,rw /system",
        "chmod 777 /data/local/tmp/x",
        "setprop persist.sys.x 1",
        "am force-stop com.example.app",
        "reboot",
        "find /sdcard -name '*.tmp' -delete",
        "find /sdcard -name '*.tmp' -exec rm {} \\;",
        "sed -i 's/a/b/' /data/system/x.xml",
        // sed \u65e0\u8bba\u8868\u9762\u662f\u5426\u53ea\u8bfb\u90fd\u8d70\u786e\u8ba4:\u811a\u672c\u80fd\u5199\u6587\u4ef6\u6216\u6267\u884c\u5b50\u547d\u4ee4,\u4e0d\u80fd\u9760\u4e8b\u540e\u6b63\u5219\u731c\u900f
        "sed -n '1,20p' /data/system/packages.list",
        "sed '1w /data/local/tmp/copied' /data/system/packages.list",
        "sed '1e id' /data/system/packages.list",
        "sed -f /data/local/tmp/script /data/system/packages.list",
        "logcat -c",
        "dmesg -c",
        "date -s 20260101",
        "sort -o /sdcard/out.txt in.txt",
        "uniq in.txt out.txt",
        "dumpsys battery set level 5",
        "ls /data; rm /data/local/tmp/x",
        "ls /data && touch /data/local/tmp/x",
    )

    @Test
    fun unknownExecutablePathsAndEnvironmentOverridesNeedApproval() = changes(
        "/data/local/tmp/cat /data/local/tmp/input",
        "./ls /data",
        "/system/bin/../../data/local/tmp/cat",
        "/data/local/tmp/toybox ls /data",
        "toybox /data/local/tmp/cat",
        "PATH=/data/local/tmp cat /data/local/tmp/input",
        "PATH=/data/local/tmp; cat /data/local/tmp/input",
        "LD_PRELOAD=/data/local/tmp/custom.so ls /data",
    )

    @Test
    fun sqliteWritesNeedTheUsersOk() = changes(
        "sqlite3 notes.db 'DELETE FROM notes'",
        "sqlite3 notes.db \"UPDATE notes SET title='x'\"",
        "sqlite3 notes.db 'select 1; drop table notes'",
        "sqlite3 notes.db 'PRAGMA journal_mode=WAL'",
        "sqlite3 notes.db 'PRAGMA wal_checkpoint'",
        "sqlite3 notes.db",
        "sqlite3 notes.db '.output /sdcard/x.txt'",
        "sqlite3 notes.db 'WITH x AS (SELECT 1) DELETE FROM notes'",
        "sqlite3 -cmd '.shell rm x' notes.db 'select 1'",
        "sqlite3 -unknownflag notes.db 'select 1'",
    )

    @Test
    fun logcatClearAndFileOutputNeedApprovalInAllOptionForms() = changes(
        "logcat -dc",
        "logcat -d -f/data/local/tmp/review.log",
        "logcat -df/data/local/tmp/review.log",
        "logcat -G16M",
        "logcat --file=/data/local/tmp/review.log",
        "logcat -d *",
    )

    @Test
    fun logcatReadOptionsRemainAvailableWithoutApproval() = readOnly(
        "logcat -d -t 100",
        "logcat -d --pid=123 -b main ActivityManager:I",
        "logcat -d -- '*:S'",
    )

    /** \u62ff\u4e0d\u51c6\u7684\u4e00\u5f8b\u5f53\u4f5c\u4f1a\u6539:\u547d\u4ee4\u66ff\u6362\u3001\u4ea4\u7ed9\u53e6\u4e00\u4e2a shell\u3001\u53d8\u91cf\u5f53\u547d\u4ee4\u3001\u6ca1\u6536\u5c3e\u7684\u5f15\u53f7\u3001here-doc\u3001\u4e0d\u8ba4\u8bc6\u7684\u547d\u4ee4\u3002 */
    @Test
    fun anythingUnclearNeedsTheUsersOk() = changes(
        "ls $(cat /sdcard/list)",
        "ls `cat /sdcard/list`",
        "X=-i; sed \$X 's/a/b/' /data/local/tmp/config",
        "X=-c; logcat \$X",
        "find /data \$ACTION",
        "echo \"\$HOME\"",
        "echo 'rm -rf /sdcard' | sh",
        "sh -c 'ls /data'",
        "\$CMD /data",
        "eval ls",
        "xargs rm < list",
        "awk '{print}' /data/x",
        "ls '/data",
        "cat <<EOF\nhi\nEOF",
        "busybox",
        "some_unknown_tool --flag",
        "env rm x",
        "ls > /sdcard/out.txt",
        "ls 2> /sdcard/err.txt",
        "",
        "   ",
    )

    /** \u5f15\u53f7\u91cc\u7684\u5206\u53f7\u3001\u7ba1\u9053\u3001\u5927\u4e8e\u53f7\u662f\u5b57,\u4e0d\u662f shell \u7684\u5199\u6cd5\u3002 */
    @Test
    fun quotedOperatorsAreJustText() = readOnly(
        "grep 'a;b|c>d' /data/x",
        "echo \"rm -rf / > x\"",
        "grep -e 'x' -e \"y && z\" /data/x",
    )
}
