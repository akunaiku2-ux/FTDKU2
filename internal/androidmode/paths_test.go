package androidmode

import (
	"strings"
	"testing"
)

func TestValidatePathAcceptsSandboxPaths(t *testing.T) {
	t.Parallel()
	policy := PathPolicy{AllowedRoots: []string{"/data/user/0/app/files/profiles/p1", "/data/user/0/app/cache/profiles/p1"}}
	for _, path := range []string{
		"/data/user/0/app/files/profiles/p1/config.toml",
		"/data/user/0/app/files/profiles/p1/sessions",
		"/data/user/0/app/cache/profiles/p1/varc",
		"/data/user/0/app/files/profiles/p1",
	} {
		if err := policy.ValidatePath("p", path); err != nil {
			t.Fatalf("ValidatePath(%q) = %v, want nil", path, err)
		}
	}
}

func TestValidatePathRejectsEscapes(t *testing.T) {
	t.Parallel()
	policy := PathPolicy{AllowedRoots: []string{"/data/user/0/app/files/profiles/p1"}}
	cases := map[string]string{
		"relative":        "relative/path",
		"empty":           "  ",
		"traversal":       "/data/user/0/app/files/profiles/p1/../../../etc/passwd",
		"tmp":             "/tmp/session",
		"etc":             "/etc/resolv.conf",
		"outside profile": "/data/user/0/app/files/profiles/other/config.toml",
		"root":            "/",
	}
	for name, path := range cases {
		t.Run(name, func(t *testing.T) {
			t.Parallel()
			if err := policy.ValidatePath("p", path); err == nil {
				t.Fatalf("ValidatePath(%q) = nil, want error", path)
			}
		})
	}
}

func TestValidatePathNoRoots(t *testing.T) {
	t.Parallel()
	var policy PathPolicy
	if err := policy.ValidatePath("p", "/anywhere"); err == nil {
		t.Fatal("ValidatePath with no roots = nil, want error")
	}
}

func TestValidateAllReportsEveryProblem(t *testing.T) {
	t.Parallel()
	policy := PathPolicy{AllowedRoots: []string{"/root/profile"}}
	err := policy.ValidateAll(map[string]string{
		"good": "/root/profile/ok",
		"bad1": "/etc/x",
		"bad2": "relative",
	})
	if err == nil {
		t.Fatal("ValidateAll = nil, want error")
	}
	message := err.Error()
	for _, want := range []string{"bad1", "bad2"} {
		if !strings.Contains(message, want) {
			t.Fatalf("error %q missing %q", message, want)
		}
	}
	if strings.Contains(message, "good") {
		t.Fatalf("error %q should not mention valid paths", message)
	}
}

func TestProfileDir(t *testing.T) {
	t.Parallel()
	got, err := ProfileDir("/data/files", "profile-1")
	if err != nil {
		t.Fatalf("ProfileDir() error = %v", err)
	}
	if want := "/data/files/profiles/profile-1"; got != want {
		t.Fatalf("ProfileDir() = %q, want %q", got, want)
	}
	for _, id := range []string{"", "  ", "../evil", "a/b", `a\b`, "a\x00b"} {
		if _, err := ProfileDir("/data/files", id); err == nil {
			t.Fatalf("ProfileDir(%q) = nil error, want rejection", id)
		}
	}
}
