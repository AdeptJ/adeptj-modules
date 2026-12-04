/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
#                                                                             #
#    Licensed under the Apache License, Version 2.0 (the "License");          #
#    you may not use this file except in compliance with the License.         #
#    You may obtain a copy of the License at                                  #
#                                                                             #
#        http://www.apache.org/licenses/LICENSE-2.0                           #
#                                                                             #
#    Unless required by applicable law or agreed to in writing, software      #
#    distributed under the License is distributed on an "AS IS" BASIS,        #
#    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. #
#    See the License for the specific language governing permissions and      #
#    limitations under the License.                                           #
#                                                                             #
###############################################################################
*/

package com.adeptj.modules.commons.validator.internal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Bean used by the validator tests. It mixes default group constraints with a constraint that only
 * belongs to the {@link Strong} group so that group selection can be exercised.
 */
class Person {

    /**
     * Marker group for constraints that are not part of the default group.
     */
    interface Strong {
    }

    @NotNull
    @Size(min = 3, max = 10)
    private final String name;

    @Min(18)
    @Max(130)
    private final int age;

    @Email
    private final String email;

    @NotBlank(groups = Strong.class)
    private final String passportNumber;

    Person(String name, int age, String email) {
        this(name, age, email, null);
    }

    Person(String name, int age, String email, String passportNumber) {
        this.name = name;
        this.age = age;
        this.email = email;
        this.passportNumber = passportNumber;
    }

    String getName() {
        return this.name;
    }

    int getAge() {
        return this.age;
    }

    String getEmail() {
        return this.email;
    }

    String getPassportNumber() {
        return this.passportNumber;
    }
}
