/*
 * Copyright 2026 Glenn Sanson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package fr.b0x.appletRunner.security;

/**
 * Thrown when a sensitive operation triggers immediate termination (e.g. under {@code --notrust}
 * or when the user chooses to abort the applet).
 */
public class SecurityViolationAbortException extends SecurityException {

    private final SecurityRequest request;

    public SecurityViolationAbortException(SecurityRequest request, String message) {
        super(message);
        this.request = request;
    }

    public SecurityRequest getRequest() {
        return request;
    }
}
