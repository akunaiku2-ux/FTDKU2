package androidmode

import (
	"os"
	"path/filepath"
	"syscall"
	"testing"
)

type fakeProbe struct {
	alive     map[int]bool
	cmdlines  map[int]string
	signalled []int
	// dieOnSignal removes the pid from alive when SIGTERM arrives.
	dieOnSignal bool
}

func (f *fakeProbe) Exists(pid int) bool { return f.alive[pid] }

func (f *fakeProbe) CommandLine(pid int) string { return f.cmdlines[pid] }

func (f *fakeProbe) Signal(pid int, _ syscall.Signal) error {
	f.signalled = append(f.signalled, pid)
	if f.dieOnSignal {
		delete(f.alive, pid)
	}
	return nil
}

func TestWriteAndReadPIDFile(t *testing.T) {
	t.Parallel()
	path := filepath.Join(t.TempDir(), "nested", "teldrive.pid")
	cleanup, err := WritePIDFile(path)
	if err != nil {
		t.Fatalf("WritePIDFile() error = %v", err)
	}
	if got := ReadPIDFile(path); got != os.Getpid() {
		t.Fatalf("ReadPIDFile() = %d, want %d", got, os.Getpid())
	}
	cleanup()
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatalf("pid file still present after cleanup: %v", err)
	}
}

func TestWritePIDFileEmptyPathIsNoop(t *testing.T) {
	t.Parallel()
	cleanup, err := WritePIDFile("  ")
	if err != nil {
		t.Fatalf("WritePIDFile(\"\") error = %v", err)
	}
	cleanup()
}

func TestReadPIDFileInvalid(t *testing.T) {
	t.Parallel()
	dir := t.TempDir()
	for name, content := range map[string]string{"junk": "abc", "zero": "0", "neg": "-5"} {
		path := filepath.Join(dir, name)
		if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
		if got := ReadPIDFile(path); got != 0 {
			t.Fatalf("ReadPIDFile(%s) = %d, want 0", name, got)
		}
	}
	if got := ReadPIDFile(filepath.Join(dir, "missing")); got != 0 {
		t.Fatalf("ReadPIDFile(missing) = %d, want 0", got)
	}
}

func TestReapOrphanKillsStaleEngine(t *testing.T) {
	t.Parallel()
	path := filepath.Join(t.TempDir(), "teldrive.pid")
	if err := os.WriteFile(path, []byte("4242\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	probe := &fakeProbe{
		alive:       map[int]bool{4242: true},
		cmdlines:    map[int]string{4242: "/data/app/lib/arm64/libteldrive.so run"},
		dieOnSignal: false,
	}
	steps := 0
	signals := ReapOrphanPID(path, probe, 3, func() {
		steps++
		if steps == 1 {
			delete(probe.alive, 4242) // process exits shortly after SIGTERM
		}
	})
	if signals != 1 {
		t.Fatalf("signals = %d, want 1 (SIGTERM only)", signals)
	}
	if len(probe.signalled) != 1 || probe.signalled[0] != 4242 {
		t.Fatalf("signalled = %v, want [4242]", probe.signalled)
	}
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatalf("pid file should be removed: %v", err)
	}
}

func TestReapOrphanEscalatesToSIGKILL(t *testing.T) {
	t.Parallel()
	path := filepath.Join(t.TempDir(), "teldrive.pid")
	if err := os.WriteFile(path, []byte("777\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	probe := &fakeProbe{
		alive:    map[int]bool{777: true},
		cmdlines: map[int]string{777: "libteldrive.so run"},
	}
	signals := ReapOrphanPID(path, probe, 2, func() {})
	if signals != 2 {
		t.Fatalf("signals = %d, want 2 (SIGTERM + SIGKILL)", signals)
	}
	if len(probe.signalled) != 2 {
		t.Fatalf("signalled = %v, want two signals", probe.signalled)
	}
}

func TestReapOrphanRefusesForeignProcess(t *testing.T) {
	t.Parallel()
	path := filepath.Join(t.TempDir(), "teldrive.pid")
	if err := os.WriteFile(path, []byte("999\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	probe := &fakeProbe{
		alive:    map[int]bool{999: true},
		cmdlines: map[int]string{999: "/usr/bin/systemd"},
	}
	signals := ReapOrphanPID(path, probe, 1, func() {})
	if signals != 0 {
		t.Fatalf("signals = %d, want 0 (must never kill foreign processes)", signals)
	}
	if len(probe.signalled) != 0 {
		t.Fatalf("signalled = %v, want none", probe.signalled)
	}
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatal("stale pid file should be cleaned")
	}
}

func TestReapOrphanMissingPIDFile(t *testing.T) {
	t.Parallel()
	probe := &fakeProbe{alive: map[int]bool{}}
	if got := ReapOrphanPID(filepath.Join(t.TempDir(), "missing"), probe, 1, func() {}); got != 0 {
		t.Fatalf("ReapOrphanPID(missing) = %d, want 0", got)
	}
}

func TestOSProcessProbeSelf(t *testing.T) {
	t.Parallel()
	probe := OSProcessProbe{}
	if !probe.Exists(os.Getpid()) {
		t.Fatal("Exists(self) = false")
	}
	if probe.Exists(-1) {
		t.Fatal("Exists(-1) = true")
	}
	if cmd := probe.CommandLine(os.Getpid()); cmd == "" {
		t.Log("warning: /proc cmdline unavailable in this environment")
	}
}
