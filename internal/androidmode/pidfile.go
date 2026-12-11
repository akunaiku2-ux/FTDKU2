package androidmode

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
)

// ProcessProbe abstracts process inspection so orphan cleanup is unit-testable
// without spawning real processes.
type ProcessProbe interface {
	// Exists reports whether pid is alive.
	Exists(pid int) bool
	// CommandLine returns the process command line (for ownership checks).
	CommandLine(pid int) string
	// Signal sends sig to pid.
	Signal(pid int, sig syscall.Signal) error
}

// OSProcessProbe is the production implementation (/proc based).
type OSProcessProbe struct{}

func (OSProcessProbe) Exists(pid int) bool {
	if pid <= 0 {
		return false
	}
	process, err := os.FindProcess(pid)
	if err != nil {
		return false
	}
	// Signal 0 probes existence without delivering anything.
	return process.Signal(syscall.Signal(0)) == nil
}

func (OSProcessProbe) CommandLine(pid int) string {
	data, err := os.ReadFile(filepath.Join("/proc", strconv.Itoa(pid), "cmdline"))
	if err != nil {
		return ""
	}
	return strings.ReplaceAll(string(data), "\x00", " ")
}

func (OSProcessProbe) Signal(pid int, sig syscall.Signal) error {
	process, err := os.FindProcess(pid)
	if err != nil {
		return err
	}
	return process.Signal(sig)
}

// EngineMarker identifies our engine binary in /proc/<pid>/cmdline so cleanup
// never kills an unrelated process that reused a stale PID.
const EngineMarker = "libteldrive.so"

// WritePIDFile writes the current PID to path (when set) and returns a cleanup
// that removes it. An empty path is a no-op (desktop mode).
func WritePIDFile(path string) (cleanup func(), err error) {
	path = strings.TrimSpace(path)
	if path == "" {
		return func() {}, nil
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return func() {}, fmt.Errorf("create pid dir: %w", err)
	}
	if err := os.WriteFile(path, []byte(strconv.Itoa(os.Getpid())+"\n"), 0o600); err != nil {
		return func() {}, fmt.Errorf("write pid file: %w", err)
	}
	return func() { RemovePIDFile(path) }, nil
}

// RemovePIDFile deletes the PID file if present.
func RemovePIDFile(path string) {
	path = strings.TrimSpace(path)
	if path == "" {
		return
	}
	_ = os.Remove(path)
}

// ReadPIDFile returns the PID recorded in path (0 when absent/invalid).
func ReadPIDFile(path string) int {
	data, err := os.ReadFile(strings.TrimSpace(path))
	if err != nil {
		return 0
	}
	pid, err := strconv.Atoi(strings.TrimSpace(string(data)))
	if err != nil || pid <= 0 {
		return 0
	}
	return pid
}

// ReapOrphanPID kills a stale engine process recorded in path. It refuses to
// signal processes whose command line does not carry EngineMarker, so a reused
// PID is never harmed. Steps: SIGTERM → bounded wait → SIGKILL → PID file
// removal. Returns the number of signals sent (0 = nothing to do).
//
// waitSteps/delay control the TERM→KILL grace in tests; production uses
// waitSteps=8 with the supplied delay.
func ReapOrphanPID(path string, probe ProcessProbe, waitSteps int, delay func()) int {
	pid := ReadPIDFile(path)
	if pid == 0 {
		RemovePIDFile(path)
		return 0
	}
	if probe == nil {
		probe = OSProcessProbe{}
	}
	if !probe.Exists(pid) {
		RemovePIDFile(path)
		return 0
	}
	command := probe.CommandLine(pid)
	if !strings.Contains(command, EngineMarker) {
		// Stale PID file reused by another process: just clean the file.
		RemovePIDFile(path)
		return 0
	}
	signals := 0
	if err := probe.Signal(pid, syscall.SIGTERM); err == nil {
		signals++
	}
	for i := 0; i < waitSteps; i++ {
		if delay != nil {
			delay()
		}
		if !probe.Exists(pid) {
			RemovePIDFile(path)
			return signals
		}
	}
	if err := probe.Signal(pid, syscall.SIGKILL); err == nil {
		signals++
	}
	if delay != nil {
		delay()
	}
	RemovePIDFile(path)
	return signals
}
