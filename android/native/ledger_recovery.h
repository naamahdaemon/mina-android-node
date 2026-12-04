// Temporary ledger files are rebuilt by Rust from the persisted frontier.
// Every supported Android node holds ledger-accounts/LOCK while using them.
// Never remove LOCK itself: unlinking a locked inode breaks mutual exclusion.
#include <dirent.h>
#include <fcntl.h>
#include <limits.h>
#include <string.h>
#include <sys/file.h>
#include <sys/stat.h>

static int accounts_filename(const char *name) {
    const char *p = name;
    if (*p < '0' || *p > '9') return 0;
    errno = 0;
    char *end;
    unsigned long long pid = strtoull(p, &end, 10);
    if (errno || pid > UINT32_MAX || *end != '-') return 0;
    p = end + 1;
    if (*p < '0' || *p > '9') return 0;
    errno = 0;
    (void)strtoull(p, &end, 10);
    return !errno && strcmp(end, ".accounts") == 0;
}

static int recover_ledger_accounts(const char *work) {
    int result = -1, removed = 0, lock = -1;
    DIR *entries = NULL;
    struct stat metadata;
    int work_fd = open(work, O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
    if (work_fd < 0) return -1;
    int directory = openat(work_fd, "ledger-accounts", O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
    int open_error = errno;
    close(work_fd);
    if (directory < 0) {
        if (open_error == ENOENT) return 0;
        errno = open_error;
        return -1;
    }
    if (fstat(directory, &metadata) != 0 || metadata.st_uid != geteuid()) goto done;
    lock = openat(directory, "LOCK", O_CREAT | O_RDWR | O_NOFOLLOW | O_CLOEXEC, 0600);
    if (lock < 0 || fstat(lock, &metadata) != 0 || !S_ISREG(metadata.st_mode)
        || metadata.st_uid != geteuid() || metadata.st_nlink != 1) goto done;
    // This is the same flock ABI used by the Android Rust node. A live or
    // suspended node keeps this lock, regardless of its PID or API state.
    if (flock(lock, LOCK_EX | LOCK_NB) != 0) goto done;
    int scan_fd = dup(directory);
    if (scan_fd < 0) goto done;
    entries = fdopendir(scan_fd);
    if (!entries) { close(scan_fd); goto done; }
    for (;;) {
        errno = 0;
        struct dirent *entry = readdir(entries);
        if (!entry) {
            if (errno) goto done;
            break;
        }
        if (!accounts_filename(entry->d_name)) continue;
        if (fstatat(directory, entry->d_name, &metadata, AT_SYMLINK_NOFOLLOW) != 0) goto done;
        if (!S_ISREG(metadata.st_mode)) continue;
        if (metadata.st_uid != geteuid() || metadata.st_nlink != 1) goto done;
        if (unlinkat(directory, entry->d_name, 0) != 0) goto done;
        removed++;
    }
    if (removed) fprintf(stderr, "[app] Recovered %d abandoned ledger accounts files under exclusive lock\n", removed);
    result = 0;
done:
    if (result != 0) fprintf(stderr, "[app] Ledger recovery refused; directory locked, unsafe or inaccessible\n");
    if (entries) closedir(entries);
    if (lock >= 0) close(lock);
    close(directory);
    return result;
}
