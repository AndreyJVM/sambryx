package mari.samba.infra;

import java.util.regex.Pattern;

/**
 * Utility for generating safe Linux commands. Enforces strict input validation to prevent Shell
 * Injection and Path Traversal. Includes defense-in-depth measures like "--" to prevent
 * Argument/Option Injection.
 */
public final class LinuxCommands {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z_][a-z0-9_.-]{0,31}$");
    private static final Pattern GROUP_PATTERN = Pattern.compile("^[a-z_][a-z0-9_.-]{0,31}$");
    private static final Pattern DANGEROUS_CHARS_PATTERN = Pattern.compile("[|&;\\$<>!\\n\\r`]");

    private LinuxCommands() {}

    /**
     * Escapes a string for safe usage in bash within single quotes. Rejects newlines to prevent
     * multi-line execution vulnerabilities.
     */
    public static String escape(String arg) {
        if (arg == null) return "''";
        if (arg.contains("\n") || arg.contains("\r")) {
            throw new SecurityException("Newlines are strictly forbidden in shell arguments.");
        }
        return "'" + arg.replace("'", "'\\''") + "'";
    }

    // --- Security Guard Methods ---

    private static String requireValidUsername(String username) {
        if (username == null || !USERNAME_PATTERN.matcher(username).matches()) {
            throw new SecurityException("Invalid username format: possible injection detected.");
        }
        return username;
    }

    private static String requireValidGroupName(String groupName) {
        if (groupName == null || !GROUP_PATTERN.matcher(groupName).matches()) {
            throw new SecurityException("Invalid group name format: possible injection detected.");
        }
        return groupName;
    }

    private static String requireValidPath(String path) {
        if (path == null || path.isBlank()) {
            throw new SecurityException("Path cannot be empty.");
        }
        if (path.contains("..")) {
            throw new SecurityException("Path traversal attempt detected (..).");
        }
        if (DANGEROUS_CHARS_PATTERN.matcher(path).find()) {
            throw new SecurityException("Path contains forbidden shell characters.");
        }
        if (!path.startsWith("/")) {
            throw new SecurityException("Path must be absolute (start with /).");
        }
        return path;
    }

    private static String requireValidAction(String action) {
        if (action == null || !action.matches("^(start|stop|restart|reload|status|is-active)$")) {
            throw new SecurityException("Invalid systemd action requested.");
        }
        return action;
    }

    private static String requireValidPid(String pid) {
        if (pid == null || !pid.matches("^\\d+$")) {
            throw new SecurityException("PID must be strictly numeric.");
        }
        return pid;
    }

    // ==========================================
    // File and Directory Operations (Safe)
    // ==========================================

    public static String cat(String path) {
        return String.format("cat -- %s", escape(requireValidPath(path)));
    }

    /** Reads at most one byte beyond the comparison limit; rejects symlinks during the metadata check. */
    public static String readComparisonFile(String path) {
        String safe = escape(requireValidPath(path));
        String script = "test -f " + safe + " && ! test -L " + safe + " && sudo -n cat -- " + safe
                + " 2>/dev/null | head -c 262145";
        return "timeout 10s bash -o pipefail -c " + escape(script);
    }

    public static String base64(String path) {
        return String.format("sudo base64 -- %s", escape(requireValidPath(path)));
    }

    /** Non-mutating probes for the sudo requirements introduced by isolated staging and backups. */
    public static String configSavePermissionProbe() {
        return "for tool in mktemp testparm ln; do sudo -n \"$tool\" --version > /dev/null 2>&1 || exit 1; done";
    }

    /** Stages stdin in the protected configuration directory before validation and replacement. */
    public static String installSmbConfStdin(String configPath) {
        String target = escape(requireValidPath(configPath));
        String template = escape(
                requireValidPath(configPath.substring(0, configPath.lastIndexOf('/')) + "/.smb.conf.update.XXXXXX"));
        String script = String.join(
                " ",
                "staged=$(sudo -n mktemp -- " + template + ") || exit 1;",
                "trap 'sudo -n rm -f -- \"$staged\" || { echo \"Configuration staging cleanup failed.\" >&2; exit 1; }' EXIT;",
                "trap 'exit 1' HUP INT TERM;",
                "sudo -n tee -- \"$staged\" > /dev/null || exit 1;",
                "sudo -n testparm -s -- \"$staged\" > /dev/null || exit 1;",
                "sudo -n cp --attributes-only --preserve=mode,ownership -- " + target + " \"$staged\" || exit 1;",
                "sudo -n mv -T -- \"$staged\" " + target + " || exit 1;");
        return "bash -c " + escape(script);
    }

    public static String uploadBase64Stdin(String targetPath) {
        return String.format("base64 -d | sudo tee -- %s > /dev/null", escape(requireValidPath(targetPath)));
    }

    public static String du(String path) {
        String safePath = escape(requireValidPath(path));
        return String.format(
                "if [ -e %s ]; then du -sh -- %s 2>/dev/null || sudo -n du -sh -- %s 2>/dev/null || echo '0 B'; else echo '0 B'; fi",
                safePath, safePath, safePath);
    }

    public static String df(String path) {
        return String.format("sudo df -kP -- %s", escape(requireValidPath(path)));
    }

    public static String findDirectories(String path) {
        String listing = String.format(
                "sudo find -L %s -mindepth 1 -maxdepth 1 ! -name '.*' -printf '%%y|%%s|%%p\\n' | sort",
                escape(requireValidPath(path)));
        return "bash -o pipefail -c " + escape(listing);
    }

    public static String mkdir(String path) {
        return String.format("sudo mkdir -p -- %s", escape(requireValidPath(path)));
    }

    public static String mkdirNew(String path) {
        return "sudo -n mkdir -m 0775 -- " + escape(requireValidPath(path));
    }

    /** Creates only a new private leaf beneath a physically allowed, root-controlled parent chain. */
    public static String createPrivateDirectory(
            String parent, String name, String owner, String group, java.util.List<String> allowedRoots) {
        String safeParent = escape(requireValidPath(parent));
        String safeOwner = escape(requireValidUsername(owner));
        String safeGroup = escape(requireValidGroupName(group));
        if (name == null || !name.matches("[a-zA-Z0-9_][a-zA-Z0-9._-]*")) {
            throw new IllegalArgumentException("Invalid private directory name.");
        }
        String allowed = allowedRoots.stream()
                .map(root -> escape(requireValidPath(root)) + "|" + escape(root + "/") + "*")
                .collect(java.util.stream.Collectors.joining("|"));
        String script = String.join(
                " ",
                "set -eu;",
                "IFS=: read -r user unused uid rest <<< \"$(getent -s files passwd " + safeOwner + ")\";",
                "[[ \"$user\" = " + safeOwner + " && \"$uid\" =~ ^[0-9]+$ && \"$uid\" -gt 0 ]] || exit 1;",
                "IFS=: read -r group unused gid rest <<< \"$(getent -s files group " + safeGroup + ")\";",
                "[[ \"$group\" = " + safeGroup + " && \"$gid\" =~ ^[0-9]+$ && \"$gid\" -gt 0 ]] || exit 1;",
                "cd -P -- " + safeParent + " || exit 1;",
                "( while :; do",
                "metadata=$(stat -c '%u:%a' -- .) || exit 1;",
                "[[ $metadata =~ ^0:([0-7]{3,4})$ ]] || exit 1;",
                "(( (8#${BASH_REMATCH[1]} & 8#022) == 0 )) || exit 1;",
                "[ \"$(pwd -P)\" != / ] || break; cd -P .. || exit 1; done ) || exit 1;",
                "physical=$(pwd -P) || exit 1; case \"$physical\" in " + allowed + ") ;; *) exit 1;; esac;",
                "target=\"$physical\"/" + escape(name) + ";",
                // A creation receipt rejects uutils versions that report success after a raced EEXIST.
                "creation=$(sudo -n mkdir -m 0700 -v -- \"$target\") || exit 1;",
                "[ -n \"$creation\" ] || exit 1;",
                "sudo -n chmod 00700 -- \"$target\" || exit 1;",
                "sudo -n chown --no-dereference --from=0 -- \"$uid:$gid\" \"$target\"");
        return "bash -c " + escape(script);
    }

    public static String chmod(String permissions, String path) {
        if (!permissions.matches("^[0-7]{3,4}$")) {
            throw new SecurityException("Invalid chmod permissions format.");
        }
        return String.format("sudo chmod %s -- %s", permissions, escape(requireValidPath(path)));
    }

    public static String copy(String source, String destination) {
        return String.format(
                "sudo cp -- %s %s", escape(requireValidPath(source)), escape(requireValidPath(destination)));
    }

    /** Publishes a completed backup without replacing an existing directory entry. */
    public static String createBackup(String source, String basePath) {
        String safeSource = escape(requireValidPath(source));
        String safeBase = escape(requireValidPath(basePath));
        String script = String.join(
                " ",
                "staged=$(sudo -n mktemp "
                        + escape(requireValidPath(
                                basePath.substring(0, basePath.lastIndexOf('/')) + "/.smb.conf.staging.XXXXXX"))
                        + ") || exit 1;",
                "trap 'sudo -n rm -f -- \"$staged\" || exit 1' EXIT;",
                "sudo -n cp -- " + safeSource + " \"$staged\" || exit 1;",
                "base=" + safeBase + ";",
                "for ((attempt=0; attempt<100; attempt++)); do",
                "candidate=$base;",
                "if ((attempt>0)); then candidate=${base}_$attempt; fi;",
                "if [ -e \"$candidate\" ] || [ -L \"$candidate\" ]; then continue; fi;",
                "sudo -n ln -T -- \"$staged\" \"$candidate\" || exit 1;",
                "printf '%s\\n' \"$candidate\"; exit 0;",
                "done;",
                "echo 'Backup name attempts exhausted.' >&2; exit 1;");
        return "bash -c " + escape(script);
    }

    public static String copyRecursive(String source, String destination) {
        return String.format(
                "sudo cp -r -- %s %s", escape(requireValidPath(source)), escape(requireValidPath(destination)));
    }

    public static String move(String source, String destination) {
        return String.format(
                "sudo mv -- %s %s", escape(requireValidPath(source)), escape(requireValidPath(destination)));
    }

    public static String removeRecursive(String path) {
        return String.format("sudo rm -rf -- %s", escape(requireValidPath(path)));
    }

    public static String listBackupsDetailed(String backupDir) {
        return String.format(
                "test -d %1$s && LC_ALL=C find -H %1$s -maxdepth 1 -name 'smb.conf.backup_*' -exec ls -ldh --time-style=\"+%%Y-%%m-%%d %%H:%%M:%%S\" -- {} +",
                escape(requireValidPath(backupDir)));
    }

    public static String cleanupOldBackups(String backupDir, int keepCount) {
        if (keepCount < 1 || keepCount > 100) throw new SecurityException("Invalid backup keep count.");
        String safeDirectory = escape(requireValidPath(backupDir));
        String script = String.join(
                " ",
                "export LC_ALL=C;",
                "backup_list=$(mktemp) || exit 1;",
                "trap 'rm -f -- \"$backup_list\"' EXIT;",
                "find " + safeDirectory + " -maxdepth 1 -type f -name 'smb.conf.backup_*' -printf '%T@ %p\\0'",
                "| sort -z -nr > \"$backup_list\" || exit 1;",
                "tail -z -n +" + (keepCount + 1) + " -- \"$backup_list\"",
                "| cut -z -d ' ' -f 2- | xargs -0 -r sudo rm --");
        return "bash -o pipefail -c " + escape(script);
    }

    // ==========================================
    // Logs and Config Verification
    // ==========================================

    public static String tail(String filePath, int lines) {
        if (lines < 1 || lines > 5000) throw new SecurityException("Invalid lines requested.");
        return String.format("sudo tail -n %d -- %s", lines, escape(requireValidPath(filePath)));
    }

    public static String testparmSilent(String filePath) {
        return String.format("testparm -s -- %s > /dev/null", escape(requireValidPath(filePath)));
    }

    public static String testparmDump() {
        return "testparm -sv 2>/dev/null";
    }

    // ==========================================
    // Systemd Services
    // ==========================================

    public static String systemctl(String action, String service) {
        if (!service.matches("^[a-zA-Z0-9_-]+$")) throw new SecurityException("Invalid service name.");
        return String.format("sudo systemctl %s -- %s", escape(requireValidAction(action)), escape(service));
    }

    // ==========================================
    // Samba Users (pdbedit / smbpasswd)
    // ==========================================

    public static String listSambaUsers() {
        return "sudo pdbedit -L";
    }

    public static String listSystemUsers() {
        return "getent passwd";
    }

    public static String checkUserExists(String username) {
        return String.format("id -- %s", escape(requireValidUsername(username)));
    }

    public static String addSystemUserWithHome(String username, String comment) {
        return String.format(
                "sudo useradd -m -s /bin/bash -c %s -- %s", escape(comment), escape(requireValidUsername(username)));
    }

    public static String deleteSystemUser(String username) {
        return String.format("sudo userdel -- %s", escape(requireValidUsername(username)));
    }

    public static String chpasswd() {
        return "sudo chpasswd";
    }

    public static String addSambaUser(String username) {
        return String.format("sudo smbpasswd -s -a %s", escape(requireValidUsername(username)));
    }

    public static String enableSambaUser(String username) {
        return String.format("sudo smbpasswd -e %s", escape(requireValidUsername(username)));
    }

    public static String changeSambaPassword(String username) {
        return String.format("sudo smbpasswd -s %s", escape(requireValidUsername(username)));
    }

    public static String deleteSambaUser(String username) {
        return String.format("sudo smbpasswd -x %s", escape(requireValidUsername(username)));
    }

    // ==========================================
    // Linux / Samba Groups (groupadd / groupdel / gpasswd / getent)
    // ==========================================

    public static String getentGroup() {
        return "getent group";
    }

    public static String addGroup(String groupName) {
        return String.format("sudo groupadd %s", escape(requireValidGroupName(groupName)));
    }

    public static String deleteGroup(String groupName) {
        return String.format("sudo groupdel %s", escape(requireValidGroupName(groupName)));
    }

    public static String addUserToGroup(String username, String groupName) {
        return String.format(
                "sudo gpasswd -a %s %s",
                escape(requireValidUsername(username)), escape(requireValidGroupName(groupName)));
    }

    public static String removeUserFromGroup(String username, String groupName) {
        return String.format(
                "sudo gpasswd -d %s %s",
                escape(requireValidUsername(username)), escape(requireValidGroupName(groupName)));
    }

    // ==========================================
    // Samba Monitoring (SMBSTATUS)
    // ==========================================

    public static String smbstatus(String flag) {
        if (!flag.matches("^-[a-zA-Z]$")) throw new SecurityException("Invalid smbstatus flag.");
        return "sudo smbstatus " + flag;
    }

    public static String kill(String pid) {
        return "sudo kill -9 " + requireValidPid(pid);
    }

    // ==========================================
    // Active Directory Integration
    // ==========================================

    public static String netAdsJoin(String username, String password) {
        return String.format("sudo net ads join -U %s", escape(username + "%" + password));
    }

    public static String netAdsLeave(String username, String password) {
        return String.format("sudo net ads leave -U %s", escape(username + "%" + password));
    }

    public static String netAdsTestJoin() {
        return "sudo net ads testjoin";
    }

    public static String writeKrb5Conf() {
        return "sudo tee /etc/krb5.conf > /dev/null";
    }
}
