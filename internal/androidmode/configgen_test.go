package androidmode

import (
	"strings"
	"testing"
)

func validInput() ConfigInput {
	return ConfigInput{
		ProfileID:           "profile-1",
		FilesDir:            "/data/user/0/app/files",
		CacheDir:            "/data/user/0/app/cache",
		Port:                18080,
		DatabaseURL:         "postgres://user:pass@ep-abc.neon.tech/teldrive?sslmode=require",
		AppID:               123456,
		AppHash:             "0123456789abcdef0123456789abcdef",
		SigningKey:          "signing-key-that-is-long-enough-1234",
		DataKey:             "data-key",
		UploadThreads:       8,
		DownloadReadParallel: 4,
	}
}

func TestRenderConfigSandboxPaths(t *testing.T) {
	t.Parallel()
	out, err := RenderConfig(validInput())
	if err != nil {
		t.Fatalf("RenderConfig() error = %v", err)
	}
	mustContain := []string{
		`address = "127.0.0.1:18080"`,
		`local-root = "/data/user/0/app/files/profiles/profile-1/local-telegram"`,
		`log-file = "/data/user/0/app/files/profiles/profile-1/teldrive.log"`,
		`directory = "/data/user/0/app/cache/profiles/profile-1/varc"`,
		`url = "postgres://user:pass@ep-abc.neon.tech/teldrive?sslmode=require"`,
		`app-id = 123456`,
		`signing-key = "signing-key-that-is-long-enough-1234"`,
	}
	for _, want := range mustContain {
		if !strings.Contains(out, want) {
			t.Fatalf("config missing %q\n---\n%s", want, out)
		}
	}
	for _, forbidden := range []string{"/tmp/", "/etc/", "log-file = \"teldrive.log\"", "./var"} {
		if strings.Contains(out, forbidden) {
			t.Fatalf("config must not contain %q\n---\n%s", forbidden, out)
		}
	}
}

func TestRenderConfigLANSharing(t *testing.T) {
	t.Parallel()
	in := validInput()
	in.LANSharing = true
	out, err := RenderConfig(in)
	if err != nil {
		t.Fatalf("RenderConfig() error = %v", err)
	}
	if !strings.Contains(out, `address = "0.0.0.0:18080"`) {
		t.Fatalf("LAN sharing config missing wildcard bind:\n%s", out)
	}
}

func TestRenderConfigValidation(t *testing.T) {
	t.Parallel()
	cases := map[string]func(*ConfigInput){
		"bad port":        func(in *ConfigInput) { in.Port = 80 },
		"zero port":       func(in *ConfigInput) { in.Port = 0 },
		"bad app id":      func(in *ConfigInput) { in.AppID = 0 },
		"short signing":   func(in *ConfigInput) { in.SigningKey = "short" },
		"empty data key":  func(in *ConfigInput) { in.DataKey = " " },
		"bad profile id":  func(in *ConfigInput) { in.ProfileID = "../evil" },
		"bad files dir":   func(in *ConfigInput) { in.FilesDir = "relative" },
	}
	for name, mutate := range cases {
		t.Run(name, func(t *testing.T) {
			t.Parallel()
			in := validInput()
			mutate(&in)
			if out, err := RenderConfig(in); err == nil {
				t.Fatalf("RenderConfig() = %q, want error", out)
			}
		})
	}
}

func TestRenderConfigDefaults(t *testing.T) {
	t.Parallel()
	in := validInput()
	in.UploadThreads = 0
	in.DownloadReadParallel = 0
	in.LogLevel = ""
	out, err := RenderConfig(in)
	if err != nil {
		t.Fatalf("RenderConfig() error = %v", err)
	}
	for _, want := range []string{"upload-threads = 8", "download-read-parallel = 4", `log-level = "info"`} {
		if !strings.Contains(out, want) {
			t.Fatalf("config missing default %q", want)
		}
	}
}
